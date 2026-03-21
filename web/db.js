/**
 * Слой БД: SQLite (по умолчанию) или PostgreSQL при заданном DATABASE_URL.
 * API: init() -> Promise, all(sql, params) -> rows[], get(sql, params) -> row|null, run(sql, params) -> { lastInsertRowid?, changes? }
 */

function toPgPlaceholders(sql) {
  let n = 0;
  return sql.replace(/\?/g, () => `$${++n}`);
}

let dbType = 'sqlite';
let sqliteDb = null;
let pgPool = null;

export async function init() {
  const url = process.env.DATABASE_URL;
  if (url) {
    const pg = await import('pg');
    const { Pool } = pg.default;
    pgPool = new Pool({ connectionString: url, max: 10 });
    dbType = 'pg';
    await initPgSchema();
    return;
  }
  const Database = (await import('better-sqlite3')).default;
  const path = await import('path');
  const { fileURLToPath } = await import('url');
  const __dirname = path.dirname(fileURLToPath(import.meta.url));
  const dataDir = process.env.DATA_DIR || __dirname;
  sqliteDb = new Database(path.join(dataDir, 'catalog.db'));
  initSqliteSchema(sqliteDb);
}

function initSqliteSchema(db) {
  db.exec(`
    CREATE TABLE IF NOT EXISTS books (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      title TEXT NOT NULL,
      author TEXT NOT NULL,
      narrator TEXT,
      description TEXT,
      cover_url TEXT,
      cover_filename TEXT,
      duration_seconds INTEGER,
      created_at TEXT DEFAULT (datetime('now')),
      updated_at TEXT DEFAULT (datetime('now'))
    )
  `);
  try {
    db.exec('ALTER TABLE books ADD COLUMN audio_filename TEXT');
  } catch (_) {}
  try {
    db.exec('ALTER TABLE books ADD COLUMN cover_filename TEXT');
  } catch (_) {}
  try {
    db.exec('ALTER TABLE books ADD COLUMN narrator TEXT');
  } catch (_) {}
  try {
    db.exec('ALTER TABLE books ADD COLUMN cycle_name TEXT');
  } catch (_) {}
  try {
    db.exec('ALTER TABLE books ADD COLUMN cycle_order INTEGER');
  } catch (_) {}
  db.exec(`
    CREATE TABLE IF NOT EXISTS book_files (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      book_id INTEGER NOT NULL,
      filename TEXT NOT NULL,
      original_name TEXT,
      sort_order INTEGER DEFAULT 0,
      FOREIGN KEY (book_id) REFERENCES books(id) ON DELETE CASCADE
    )
  `);
  db.exec(`
    CREATE TABLE IF NOT EXISTS book_text_files (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      book_id INTEGER NOT NULL,
      filename TEXT NOT NULL,
      original_name TEXT,
      mime TEXT,
      created_at TEXT DEFAULT (datetime('now')),
      FOREIGN KEY (book_id) REFERENCES books(id) ON DELETE CASCADE
    )
  `);
  db.exec(`
    CREATE TABLE IF NOT EXISTS book_texts (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      book_id INTEGER NOT NULL UNIQUE,
      filename TEXT NOT NULL,
      original_name TEXT,
      created_at TEXT DEFAULT (datetime('now')),
      updated_at TEXT DEFAULT (datetime('now')),
      FOREIGN KEY (book_id) REFERENCES books(id) ON DELETE CASCADE
    )
  `);
  const withAudio = db.prepare('SELECT id, audio_filename FROM books WHERE audio_filename IS NOT NULL').all();
  const insertBookFile = db.prepare('INSERT INTO book_files (book_id, filename, original_name, sort_order) VALUES (?, ?, ?, ?)');
  for (const row of withAudio) {
    const existing = db.prepare('SELECT id FROM book_files WHERE book_id = ?').get(row.id);
    if (!existing) {
      const orig = (row.audio_filename || '').replace(/^\d+_|^book_\d+_\d+_/, '');
      insertBookFile.run(row.id, row.audio_filename, orig || null, 0);
    }
  }
}

async function initPgSchema() {
  const client = await pgPool.connect();
  try {
    await client.query(`
      CREATE TABLE IF NOT EXISTS books (
        id SERIAL PRIMARY KEY,
        title TEXT NOT NULL,
        author TEXT NOT NULL,
        narrator TEXT,
        description TEXT,
        cover_url TEXT,
        cover_filename TEXT,
        duration_seconds INTEGER,
        cycle_name TEXT,
        cycle_order INTEGER,
        created_at TIMESTAMPTZ DEFAULT NOW(),
        updated_at TIMESTAMPTZ DEFAULT NOW()
      )
    `);
    // Миграция для уже существующих БД без полей цикла
    await client.query(
      `ALTER TABLE books ADD COLUMN IF NOT EXISTS cycle_name TEXT`,
    ).catch(() => {});
    await client.query(
      `ALTER TABLE books ADD COLUMN IF NOT EXISTS cycle_order INTEGER`,
    ).catch(() => {});
    await client.query(`
      CREATE TABLE IF NOT EXISTS book_files (
        id SERIAL PRIMARY KEY,
        book_id INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE,
        filename TEXT NOT NULL,
        original_name TEXT,
        sort_order INTEGER DEFAULT 0
      )
    `);
    await client.query(`
      CREATE TABLE IF NOT EXISTS book_texts (
        id SERIAL PRIMARY KEY,
        book_id INTEGER NOT NULL UNIQUE REFERENCES books(id) ON DELETE CASCADE,
        filename TEXT NOT NULL,
        original_name TEXT,
        created_at TIMESTAMPTZ DEFAULT NOW(),
        updated_at TIMESTAMPTZ DEFAULT NOW()
      )
    `);
    await client.query(`
      CREATE TABLE IF NOT EXISTS book_text_files (
        id SERIAL PRIMARY KEY,
        book_id INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE,
        filename TEXT NOT NULL,
        original_name TEXT,
        mime TEXT,
        created_at TIMESTAMPTZ DEFAULT NOW()
      )
    `);
  } finally {
    client.release();
  }
}

export function all(sql, params = []) {
  if (dbType === 'sqlite') {
    return Promise.resolve(sqliteDb.prepare(sql).all(...params));
  }
  return pgPool.query(toPgPlaceholders(sql), params).then(r => r.rows);
}

export function get(sql, params = []) {
  if (dbType === 'sqlite') {
    return Promise.resolve(sqliteDb.prepare(sql).get(...params) ?? null);
  }
  return pgPool.query(toPgPlaceholders(sql), params).then(r => r.rows[0] ?? null);
}

export function run(sql, params = []) {
  if (dbType === 'sqlite') {
    const info = sqliteDb.prepare(sql).run(...params);
    return Promise.resolve({ lastInsertRowid: info.lastInsertRowid, changes: info.changes });
  }
  let q = sql;
  if (/^\s*INSERT\s+/i.test(sql) && !/RETURNING\s+/i.test(sql)) {
    q += ' RETURNING id';
  }
  return pgPool.query(toPgPlaceholders(q), params).then(r => {
    const row = r.rows && r.rows[0];
    return {
      lastInsertRowid: row && row.id != null ? row.id : undefined,
      changes: r.rowCount ?? 0,
    };
  });
}

export function isPg() {
  return dbType === 'pg';
}

/** Выражение для текущего времени в UPDATE (SQLite: datetime('now'), PG: NOW()) */
export function nowExpr() {
  return dbType === 'pg' ? 'NOW()' : "datetime('now')";
}
