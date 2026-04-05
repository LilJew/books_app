#!/usr/bin/env node
/**
 * Исправляет original_name в БД после старых загрузок (UTF-8 в multipart
 * был прочитан как Latin-1 → «Ð¤Ð°Ð½Ð½Ð°…»).
 *
 * SQLite: задайте DATA_DIR (каталог с catalog.db) или запускайте из папки web.
 * PostgreSQL: DATABASE_URL
 *
 *   node scripts/fix-original-names.mjs
 *   node scripts/fix-original-names.mjs --dry-run
 */

import { dirname, join, basename } from 'path';
import { fileURLToPath } from 'url';
import Database from 'better-sqlite3';

const __dirname = dirname(fileURLToPath(import.meta.url));
const webRoot = dirname(__dirname);

const dryRun = process.argv.includes('--dry-run');

function decodeFromLatin1Utf8Mojibake(original) {
  if (original == null || original === '') return null;
  const base = basename(String(original).replace(/\0/g, ''));
  try {
    const decoded = Buffer.from(base, 'latin1').toString('utf8').normalize('NFC').trim().slice(0, 500);
    return decoded || null;
  } catch {
    return null;
  }
}

/** Обновляем только если похоже на типичную поломку кодировки */
function tryFixStoredOriginalName(original) {
  if (original == null || original === '') return null;
  const orig = String(original);
  const origHasCyr = /[\u0400-\u04FF]/.test(orig);
  const looksMojibake = /[ÐÑ]/.test(orig) || (/[^\x00-\x7F]/.test(orig) && !origHasCyr);
  if (origHasCyr && !/[ÐÑ]/.test(orig)) return null;

  const decoded = decodeFromLatin1Utf8Mojibake(orig);
  if (!decoded || decoded === orig) return null;

  const decHasCyr = /[\u0400-\u04FF]/.test(decoded);
  if (decHasCyr) return decoded;
  if (looksMojibake && !/[ÐÑ]/.test(decoded)) return decoded;
  return null;
}

async function fixPg() {
  const { default: pg } = await import('pg');
  const pool = new pg.Pool({ connectionString: process.env.DATABASE_URL });
  let updated = 0;
  try {
    for (const table of ['book_files', 'book_text_files', 'book_texts']) {
      const { rows } = await pool.query(`SELECT id, original_name FROM ${table} WHERE original_name IS NOT NULL AND original_name != ''`).catch(() => ({ rows: [] }));
      for (const row of rows) {
        const fixed = tryFixStoredOriginalName(row.original_name);
        if (fixed == null) continue;
        console.log(`[${table}#${row.id}] ${row.original_name.slice(0, 60)}… → ${fixed.slice(0, 60)}…`);
        if (!dryRun) {
          await pool.query(`UPDATE ${table} SET original_name = $1 WHERE id = $2`, [fixed, row.id]);
        }
        updated++;
      }
    }
  } finally {
    await pool.end();
  }
  return updated;
}

function fixSqlite() {
  const dataDir = process.env.DATA_DIR || webRoot;
  const dbPath = join(dataDir, 'catalog.db');
  console.log(`БД: ${dbPath}${dryRun ? ' (dry-run)' : ''}`);
  const db = new Database(dbPath);
  let updated = 0;
  try {
    for (const table of ['book_files', 'book_text_files', 'book_texts']) {
      let list;
      try {
        list = db.prepare(`SELECT id, original_name FROM ${table} WHERE original_name IS NOT NULL AND original_name != ''`).all();
      } catch {
        continue;
      }
      const stmt = db.prepare(`UPDATE ${table} SET original_name = ? WHERE id = ?`);
      for (const row of list) {
        const fixed = tryFixStoredOriginalName(row.original_name);
        if (fixed == null) continue;
        console.log(`[${table}#${row.id}] ${String(row.original_name).slice(0, 60)}… → ${fixed.slice(0, 60)}…`);
        if (!dryRun) stmt.run(fixed, row.id);
        updated++;
      }
    }
  } finally {
    db.close();
  }
  return updated;
}

async function main() {
  if (process.env.DATABASE_URL) {
    console.log('Режим: PostgreSQL');
    const n = await fixPg();
    console.log(dryRun ? `Будет обновлено записей: ${n}` : `Обновлено записей: ${n}`);
  } else {
    console.log('Режим: SQLite');
    const n = fixSqlite();
    console.log(dryRun ? `Будет обновлено записей: ${n}` : `Обновлено записей: ${n}`);
  }
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
