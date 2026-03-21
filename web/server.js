import express from 'express';
import multer from 'multer';
import { fileURLToPath } from 'url';
import { dirname, join } from 'path';
import { mkdirSync, existsSync, unlinkSync, renameSync, readFileSync, statSync } from 'fs';
import * as db from './db.js';

const __dirname = dirname(fileURLToPath(import.meta.url));
const app = express();
const PORT = process.env.PORT || 3000;

const DATA_DIR = process.env.DATA_DIR || __dirname;
const UPLOADS_DIR = join(DATA_DIR, 'uploads');
if (!existsSync(UPLOADS_DIR)) mkdirSync(UPLOADS_DIR, { recursive: true });

function safeFilename(name) {
  return (name || 'audio').replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 120) || 'audio';
}

/** Папка для книги по названию (безопасное имя для ФС). */
function safeFolderName(title, bookId) {
  const s = (title || '')
    .replace(/[<>:"/\\|?*\x00-\x1f]/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80);
  return s || `book_${bookId}`;
}

function contentTypeForAudio(filename) {
  const ext = (String(filename || '').split('.').pop() || '').toLowerCase();
  switch (ext) {
    case 'mp3': return 'audio/mpeg';
    case 'm4a': return 'audio/mp4';
    case 'm4b': return 'audio/mp4';
    case 'aac': return 'audio/aac';
    case 'ogg': return 'audio/ogg';
    case 'wav': return 'audio/wav';
    case 'flac': return 'audio/flac';
    default: return 'application/octet-stream';
  }
}

/** Сохраняем в общую папку; в обработчике переносим в папку книги */
const storage = multer.diskStorage({
  destination: (req, file, cb) => cb(null, UPLOADS_DIR),
  filename: (req, file, cb) => {
    const id = req.params.id;
    const ext = (file.originalname && file.originalname.includes('.'))
      ? file.originalname.slice(file.originalname.lastIndexOf('.')).toLowerCase() : '.mp3';
    const base = safeFilename(file.originalname?.replace(/\.[^.]+$/, '') || 'part');
    cb(null, `book_${id}_${Date.now()}_${base}${ext}`);
  },
});
const upload = multer({
  storage,
  limits: { fileSize: 500 * 1024 * 1024 },
  fileFilter: (req, file, cb) => {
    const ok = /^audio\//.test(file.mimetype) || /\.(mp3|m4a|m4b|ogg|wav|aac|flac)$/i.test(file.originalname || '');
    cb(null, !!ok);
  },
});

const uploadText = multer({
  storage,
  limits: { fileSize: 50 * 1024 * 1024 },
  fileFilter: (req, file, cb) => {
    const ok =
      /^text\//.test(file.mimetype) ||
      /^(application\/pdf|application\/epub\+zip)$/i.test(file.mimetype) ||
      /\.(txt|md|html?|fb2|epub|pdf|rtf)$/i.test(file.originalname || '');
    cb(null, !!ok);
  },
});

const coverStorage = multer.diskStorage({
  destination: (req, file, cb) => cb(null, UPLOADS_DIR),
  filename: (req, file, cb) => {
    const id = req.params.id;
    const ext = (file.originalname && file.originalname.includes('.'))
      ? file.originalname.slice(file.originalname.lastIndexOf('.')).toLowerCase() : '.jpg';
    const safe = (file.originalname || 'cover').replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 80) || 'cover';
    cb(null, `cover_${id}_${safe}${ext}`);
  },
});
const uploadCover = multer({
  storage: coverStorage,
  limits: { fileSize: 5 * 1024 * 1024 },
  fileFilter: (req, file, cb) => {
    const ok = /^image\//.test(file.mimetype) || /\.(jpe?g|png|gif|webp)$/i.test(file.originalname || '');
    cb(null, !!ok);
  },
});

app.use(express.json());
app.use(express.static(join(__dirname, 'public')));

// GET /api/books — список всех книг (добавляем количество файлов и первый файл для обратной совместимости)
app.get('/api/books', async (req, res) => {
  try {
    const books = await db.all(`
      SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, cycle_name, cycle_order, created_at, updated_at
      FROM books ORDER BY updated_at DESC
    `);
    const filesByBook = await db.all('SELECT book_id, filename, id FROM book_files ORDER BY book_id, sort_order');
    const firstByBook = {};
    const countByBook = {};
    for (const f of filesByBook) {
      if (!firstByBook[f.book_id]) firstByBook[f.book_id] = { filename: f.filename, id: f.id };
      countByBook[f.book_id] = (countByBook[f.book_id] || 0) + 1;
    }
    const textByBookFiles = {};
    const countByBookTextFiles = {};
    for (const t of await db.all('SELECT book_id, filename, original_name, id FROM book_text_files ORDER BY id DESC')) {
      if (!textByBookFiles[t.book_id]) {
        textByBookFiles[t.book_id] = { filename: t.filename, original_name: t.original_name };
      }
      countByBookTextFiles[t.book_id] = (countByBookTextFiles[t.book_id] || 0) + 1;
    }

    // Legacy table compatibility: if user still has only old `book_texts`, we report it as 1 file.
    const textByBookLegacy = {};
    for (const t of await db.all('SELECT book_id, filename, original_name FROM book_texts')) {
      if (!textByBookLegacy[t.book_id]) textByBookLegacy[t.book_id] = { filename: t.filename, original_name: t.original_name };
    }
    const result = books.map(b => ({
      ...b,
      audio_filename: firstByBook[b.id]?.filename || null,
      audio_files_count: countByBook[b.id] || 0,
      text_filename: textByBookFiles[b.id]?.filename || textByBookLegacy[b.id]?.filename || null,
      text_files_count: countByBookTextFiles[b.id] ? countByBookTextFiles[b.id] : (textByBookLegacy[b.id] ? 1 : 0),
    }));
    res.json(result);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/duplicates — группы дубликатов (одинаковые название + автор; чтец не учитываем, пустой чтец тоже дубликат)
app.get('/api/books/duplicates', async (req, res) => {
  try {
    const books = await db.all(`
      SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, created_at, updated_at
      FROM books ORDER BY id
    `);
    const countByBook = {};
    for (const row of await db.all('SELECT book_id FROM book_files')) {
      countByBook[row.book_id] = (countByBook[row.book_id] || 0) + 1;
    }
    const key = (b) => `${(b.title || '').trim().toLowerCase()}\n${(b.author || '').trim().toLowerCase()}`;
    const byKey = {};
    for (const b of books) {
      const k = key(b);
      if (!byKey[k]) byKey[k] = [];
      byKey[k].push({ ...b, audio_files_count: countByBook[b.id] || 0 });
    }
    const groups = [];
    for (const k of Object.keys(byKey)) {
      const arr = byKey[k];
      if (arr.length <= 1) continue;
      arr.sort((a, b) => (b.audio_files_count - a.audio_files_count) || (b.id - a.id));
      groups.push({ key: k, books: arr, keepId: arr[0].id, removeIds: arr.slice(1).map(b => b.id) });
    }
    res.json({ groups, totalDuplicateBooks: groups.reduce((s, g) => s + g.removeIds.length, 0) });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// POST /api/books/deduplicate — удалить дубликаты (оставляем по одной на пару название+автор; чтец не учитываем)
app.post('/api/books/deduplicate', async (req, res) => {
  try {
    const books = await db.all('SELECT id, title, author, cover_filename FROM books ORDER BY id');
    const countByBook = {};
    for (const row of await db.all('SELECT book_id FROM book_files')) {
      countByBook[row.book_id] = (countByBook[row.book_id] || 0) + 1;
    }
    const key = (b) => `${(b.title || '').trim().toLowerCase()}\n${(b.author || '').trim().toLowerCase()}`;
    const byKey = {};
    for (const b of books) {
      const k = key(b);
      if (!byKey[k]) byKey[k] = [];
      byKey[k].push(b);
    }
    const toRemove = [];
    for (const arr of Object.values(byKey)) {
      if (arr.length <= 1) continue;
      arr.sort((a, b) => (countByBook[b.id] || 0) - (countByBook[a.id] || 0) || b.id - a.id);
      toRemove.push(...arr.slice(1));
    }
    let removed = 0;
    for (const book of toRemove) {
      const id = book.id;
      const fileRows = await db.all('SELECT filename FROM book_files WHERE book_id = ?', [id]);
      for (const row of fileRows) {
        const path = join(UPLOADS_DIR, row.filename);
        if (existsSync(path)) unlinkSync(path);
      }
      await db.run('DELETE FROM book_files WHERE book_id = ?', [id]);
      const textRow = await db.get('SELECT filename FROM book_texts WHERE book_id = ?', [id]);
      if (textRow?.filename) {
        const path = join(UPLOADS_DIR, textRow.filename);
        if (existsSync(path)) unlinkSync(path);
      }
      await db.run('DELETE FROM book_texts WHERE book_id = ?', [id]);
      if (book.cover_filename) {
        const path = join(UPLOADS_DIR, book.cover_filename);
        if (existsSync(path)) unlinkSync(path);
      }
      await db.run('DELETE FROM books WHERE id = ?', [id]);
      removed++;
    }
    res.json({ removed, message: `Удалено дубликатов: ${removed}` });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// ВАЖНО: статические сегменты (/cycles, /duplicates) — ДО маршрута /:id, иначе Express примет "cycles" за id.
// GET /api/books/cycles — сгруппированные циклы (series) с порядком книг
app.get('/api/books/cycles', async (req, res) => {
  try {
    const books = await db.all(`
      SELECT
        id, title, author, narrator, description, cover_url, cover_filename, duration_seconds,
        cycle_name, cycle_order
      FROM books
      WHERE cycle_name IS NOT NULL AND trim(cycle_name) != ''
      ORDER BY cycle_name, COALESCE(cycle_order, 2147483647), id
    `);

    const audioCounts = {};
    for (const row of await db.all('SELECT book_id, COUNT(*) AS cnt FROM book_files GROUP BY book_id')) {
      audioCounts[row.book_id] = row.cnt;
    }

    const textCounts = {};
    for (const row of await db.all('SELECT book_id, COUNT(*) AS cnt FROM book_text_files GROUP BY book_id')) {
      textCounts[row.book_id] = row.cnt;
    }

    const legacyTextPresence = {};
    for (const row of await db.all('SELECT book_id FROM book_texts GROUP BY book_id')) {
      legacyTextPresence[row.book_id] = 1;
    }

    const byCycle = {};
    for (const b of books) {
      const name = String(b.cycle_name || '').trim();
      if (!byCycle[name]) byCycle[name] = [];
      const hasAudio = (audioCounts[b.id] || 0) > 0;
      const hasText = (textCounts[b.id] || 0) > 0 || !!legacyTextPresence[b.id];
      byCycle[name].push({
        id: b.id,
        title: b.title,
        author: b.author,
        narrator: b.narrator || null,
        description: b.description || null,
        cover_url: b.cover_url || null,
        cover_filename: b.cover_filename || null,
        duration_seconds: b.duration_seconds || null,
        cycle_name: name,
        cycle_order: b.cycle_order ?? null,
        hasAudio,
        hasText,
      });
    }

    const cycles = Object.keys(byCycle)
      .sort((a, b) => a.localeCompare(b, 'ru'))
      .map(name => ({ cycle_name: name, books: byCycle[name] }));

    res.json({ cycles });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id — одна книга (с массивом audio_files)
app.get('/api/books/:id', async (req, res) => {
  try {
    const book = await db.get('SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, cycle_name, cycle_order, created_at, updated_at FROM books WHERE id = ?', [Number(req.params.id)]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    const audioFiles = await db.all('SELECT id, filename, original_name, sort_order FROM book_files WHERE book_id = ? ORDER BY sort_order, id', [book.id]);
    const textFiles = await db.all('SELECT id, filename, original_name, mime, created_at FROM book_text_files WHERE book_id = ? ORDER BY id DESC', [book.id]);
    const legacyTextRow = await db.get('SELECT filename, original_name FROM book_texts WHERE book_id = ?', [book.id]);
    const mergedTextFiles = textFiles.length
      ? textFiles
      : (legacyTextRow ? [{ id: null, filename: legacyTextRow.filename, original_name: legacyTextRow.original_name, mime: null, created_at: null }] : []);
    res.json({
      ...book,
      audio_files: audioFiles,
      audio_filename: audioFiles[0]?.filename || null,
      text_files: mergedTextFiles,
      text_files_count: mergedTextFiles.length,
    });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// POST /api/books/:id/text — загрузить текстовый файл книги (txt/fb2/epub/pdf/…)
app.post('/api/books/:id/text', uploadText.single('file'), async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT id, title FROM books WHERE id = ?', [id]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    if (!req.file) return res.status(400).json({ error: 'file is required' });

    const folder = safeFolderName(book.title, id);
    const dir = join(UPLOADS_DIR, folder);
    if (!existsSync(dir)) mkdirSync(dir, { recursive: true });

    const fromPath = join(UPLOADS_DIR, req.file.filename);
    const newFilename = `${folder}/${req.file.filename}`;
    const toPath = join(UPLOADS_DIR, newFilename);
    if (existsSync(fromPath)) renameSync(fromPath, toPath);

    const originalName = req.file.originalname || newFilename.replace(/^book_\d+_\d+_/, '');
    await db.run(
      'INSERT INTO book_text_files (book_id, filename, original_name, mime) VALUES (?, ?, ?, ?)',
      [id, newFilename, originalName, req.file.mimetype || null],
    );
    await db.run(`UPDATE books SET updated_at = ${db.nowExpr()} WHERE id = ?`, [id]);

    const b = await db.get('SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, created_at, updated_at FROM books WHERE id = ?', [id]);
    const audioFiles = await db.all('SELECT id, filename, original_name, sort_order FROM book_files WHERE book_id = ? ORDER BY sort_order, id', [id]);
    const textFiles = await db.all('SELECT id, filename, original_name, mime, created_at FROM book_text_files WHERE book_id = ? ORDER BY id DESC', [id]);
    res.json({
      ...b,
      audio_files: audioFiles,
      audio_filename: audioFiles[0]?.filename || null,
      text_files: textFiles,
      text_files_count: textFiles.length,
    });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/text — скачать последнюю текстовую версию (или legacy-версию)
app.get('/api/books/:id/text', async (req, res) => {
  try {
    const bookId = Number(req.params.id);
    if (!Number.isFinite(bookId)) return res.status(400).json({ error: 'Bad request' });

    const latest = await db.get(
      'SELECT filename, original_name FROM book_text_files WHERE book_id = ? ORDER BY id DESC LIMIT 1',
      [bookId],
    );
    const legacy = latest ? null : await db.get('SELECT filename, original_name FROM book_texts WHERE book_id = ?', [bookId]);
    const row = latest || legacy;
    if (!row) return res.status(404).json({ error: 'Not found' });

    const filePath = join(UPLOADS_DIR, row.filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    const downloadName = row.original_name || row.filename.split('/').pop() || 'book.txt';
    res.setHeader('Content-Disposition', `attachment; filename="${downloadName}"`);
    res.sendFile(filePath);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/text/content — inline-контент последней версии (только txt/md/html, ограничение по размеру)
app.get('/api/books/:id/text/content', async (req, res) => {
  try {
    const bookId = Number(req.params.id);
    if (!Number.isFinite(bookId)) return res.status(400).json({ error: 'Bad request' });

    const latest = await db.get(
      'SELECT filename, mime FROM book_text_files WHERE book_id = ? ORDER BY id DESC LIMIT 1',
      [bookId],
    );
    const legacy = latest ? null : await db.get('SELECT filename, NULL AS mime FROM book_texts WHERE book_id = ?', [bookId]);
    const row = latest || legacy;
    if (!row) return res.status(404).json({ error: 'Not found' });

    const filePath = join(UPLOADS_DIR, row.filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    const ext = (row.filename.split('.').pop() || '').toLowerCase();
    const canInline = ['txt', 'md', 'html', 'htm'].includes(ext) || (row.mime && /^text\//.test(row.mime));
    if (!canInline) return res.status(415).json({ error: 'Unsupported for inline view' });
    const st = statSync(filePath);
    if (st.size > 2 * 1024 * 1024) return res.status(413).json({ error: 'Text file is too large for inline view' });
    const content = readFileSync(filePath, 'utf8');
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    res.send(content);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/texts — список текстовых версий
app.get('/api/books/:id/texts', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const rows = await db.all('SELECT id, filename, original_name, mime, created_at FROM book_text_files WHERE book_id = ? ORDER BY id DESC', [id]);
    res.json({ items: rows });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/text/:textId — скачать конкретную текстовую версию
app.get('/api/books/:id/text/:textId', async (req, res) => {
  try {
    const bookId = Number(req.params.id);
    const textId = Number(req.params.textId);
    if (!Number.isFinite(bookId) || !Number.isFinite(textId)) return res.status(400).json({ error: 'Bad request' });
    const row = await db.get('SELECT filename, original_name FROM book_text_files WHERE id = ? AND book_id = ?', [textId, bookId]);
    if (!row) return res.status(404).json({ error: 'Not found' });
    const filePath = join(UPLOADS_DIR, row.filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    const downloadName = row.original_name || row.filename.split('/').pop() || 'book.txt';
    res.setHeader('Content-Disposition', `attachment; filename="${downloadName}"`);
    res.sendFile(filePath);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/text/:textId/content — просмотр (только для txt/md/html, ограничение по размеру)
app.get('/api/books/:id/text/:textId/content', async (req, res) => {
  try {
    const bookId = Number(req.params.id);
    const textId = Number(req.params.textId);
    const row = await db.get('SELECT filename, mime FROM book_text_files WHERE id = ? AND book_id = ?', [textId, bookId]);
    if (!row) return res.status(404).json({ error: 'Not found' });
    const filePath = join(UPLOADS_DIR, row.filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    const ext = (row.filename.split('.').pop() || '').toLowerCase();
    const canInline = ['txt', 'md', 'html', 'htm'].includes(ext) || (row.mime && /^text\//.test(row.mime));
    if (!canInline) return res.status(415).json({ error: 'Unsupported for inline view' });
    const st = statSync(filePath);
    if (st.size > 2 * 1024 * 1024) return res.status(413).json({ error: 'Text file is too large for inline view' });
    const content = readFileSync(filePath, 'utf8');
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    res.send(content);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// DELETE /api/books/:id/text/:textId — удалить текстовую версию
app.delete('/api/books/:id/text/:textId', async (req, res) => {
  try {
    const bookId = Number(req.params.id);
    const textId = Number(req.params.textId);
    const row = await db.get('SELECT filename FROM book_text_files WHERE id = ? AND book_id = ?', [textId, bookId]);
    if (!row) return res.status(404).json({ error: 'Not found' });
    const filePath = join(UPLOADS_DIR, row.filename);
    if (existsSync(filePath)) unlinkSync(filePath);
    await db.run('DELETE FROM book_text_files WHERE id = ?', [textId]);
    await db.run(`UPDATE books SET updated_at = ${db.nowExpr()} WHERE id = ?`, [bookId]);
    res.status(204).send();
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// POST /api/books — добавить книгу
app.post('/api/books', async (req, res) => {
  try {
    const { title, author, narrator, description, cover_url, duration_seconds, cycle_name, cycle_order } = req.body || {};
    if (!title || !author) {
      return res.status(400).json({ error: 'title and author are required' });
    }
    const cycleName = cycle_name != null ? String(cycle_name).trim() : null;
    const cycleOrderParsed =
      cycle_order == null || String(cycle_order).trim() === '' ? null : Number(cycle_order);
    const cycleOrderValue = cycleOrderParsed != null && Number.isFinite(cycleOrderParsed) ? cycleOrderParsed : null;
    const info = await db.run(`
      INSERT INTO books (title, author, narrator, description, cover_url, duration_seconds, cycle_name, cycle_order)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?)
    `, [
      String(title).trim(),
      String(author).trim(),
      narrator ? String(narrator).trim() : null,
      description ? String(description).trim() : null,
      cover_url ? String(cover_url).trim() : null,
      duration_seconds != null ? Number(duration_seconds) : null,
      cycleName && cycleName !== 'null' ? cycleName : null,
      cycleOrderValue,
    ]);
    const id = info.lastInsertRowid;
    const folder = safeFolderName(String(title).trim(), id);
    const dir = join(UPLOADS_DIR, folder);
    if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
    const book = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    res.status(201).json(book);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// PUT /api/books/:id — обновить книгу
app.put('/api/books/:id', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const existing = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    if (!existing) return res.status(404).json({ error: 'Not found' });
    const { title, author, narrator, description, cover_url, duration_seconds, cycle_name, cycle_order } = req.body || {};
    const now = db.nowExpr();
    const nextCycleName =
      cycle_name !== undefined
        ? (cycle_name == null || String(cycle_name).trim() === '' ? null : String(cycle_name).trim())
        : existing.cycle_name;
    const nextCycleOrder =
      cycle_order !== undefined
        ? (() => {
            if (cycle_order == null || String(cycle_order).trim() === '') return null;
            const v = Number(cycle_order);
            return Number.isFinite(v) ? v : null;
          })()
        : existing.cycle_order;
    await db.run(`
      UPDATE books
      SET title = ?, author = ?, narrator = ?, description = ?, cover_url = ?, duration_seconds = ?, cycle_name = ?, cycle_order = ?, updated_at = ${now}
      WHERE id = ?
    `, [
      title != null ? String(title).trim() : existing.title,
      author != null ? String(author).trim() : existing.author,
      narrator !== undefined ? (narrator ? String(narrator).trim() : null) : existing.narrator,
      description !== undefined ? (description ? String(description).trim() : null) : existing.description,
      cover_url !== undefined ? (cover_url ? String(cover_url).trim() : null) : existing.cover_url,
      duration_seconds !== undefined ? (duration_seconds != null ? Number(duration_seconds) : null) : existing.duration_seconds,
      nextCycleName,
      nextCycleOrder,
      id,
    ]);
    const book = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    res.json(book);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// POST /api/books/:id/file — добавить аудиофайл к книге (последовательно, несколько файлов на одну книгу)
app.post('/api/books/:id/file', upload.single('file'), async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT id, title FROM books WHERE id = ?', [id]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    if (!req.file) return res.status(400).json({ error: 'file is required' });
    const folder = safeFolderName(book.title, id);
    const dir = join(UPLOADS_DIR, folder);
    if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
    const fromPath = join(UPLOADS_DIR, req.file.filename);
    const newFilename = `${folder}/${req.file.filename}`;
    const toPath = join(UPLOADS_DIR, newFilename);
    if (existsSync(fromPath)) renameSync(fromPath, toPath);
    const originalName = req.file.originalname || newFilename.replace(/^book_\d+_\d+_/, '');
    const maxOrder = await db.get('SELECT COALESCE(MAX(sort_order), -1) + 1 AS next FROM book_files WHERE book_id = ?', [id]);
    const sortOrder = maxOrder?.next ?? 0;
    await db.run('INSERT INTO book_files (book_id, filename, original_name, sort_order) VALUES (?, ?, ?, ?)', [id, newFilename, originalName, sortOrder]);
    await db.run(`UPDATE books SET updated_at = ${db.nowExpr()} WHERE id = ?`, [id]);
    const audioFiles = await db.all('SELECT id, filename, original_name, sort_order FROM book_files WHERE book_id = ? ORDER BY sort_order, id', [id]);
    const b = await db.get('SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, created_at, updated_at FROM books WHERE id = ?', [id]);
    res.json({ ...b, audio_files: audioFiles, audio_filename: audioFiles[0]?.filename || null });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/file — скачать первый аудиофайл книги (обратная совместимость)
// GET /api/books/:id/file/:fileId — скачать конкретный файл по id из audio_files
app.get('/api/books/:id/file/:fileId?', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const fileId = req.params.fileId ? Number(req.params.fileId) : null;
    let row;
    if (fileId) {
      row = await db.get('SELECT filename, original_name FROM book_files WHERE id = ? AND book_id = ?', [fileId, id]);
    } else {
      row = await db.get('SELECT filename, original_name FROM book_files WHERE book_id = ? ORDER BY sort_order, id LIMIT 1', [id]);
    }
    if (!row) return res.status(404).json({ error: 'Not found' });
    const filePath = join(UPLOADS_DIR, row.filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    const downloadName = row.original_name || row.filename.replace(/^book_\d+_\d+_/, '');
    res.setHeader('Content-Type', contentTypeForAudio(row.filename));
    // Для воспроизведения в браузере лучше inline (attachment мешает некоторым браузерам/плеерам).
    res.setHeader('Content-Disposition', `inline; filename="${downloadName}"`);
    res.sendFile(filePath);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// DELETE /api/books/:id/file — удалить один файл (query ?fileId=) или все файлы книги
app.delete('/api/books/:id/file', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const fileId = req.query.fileId ? Number(req.query.fileId) : null;
    const book = await db.get('SELECT id FROM books WHERE id = ?', [id]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    if (fileId) {
      const row = await db.get('SELECT filename FROM book_files WHERE id = ? AND book_id = ?', [fileId, id]);
      if (row) {
        const path = join(UPLOADS_DIR, row.filename);
        if (existsSync(path)) unlinkSync(path);
        await db.run('DELETE FROM book_files WHERE id = ?', [fileId]);
      }
    } else {
      const rows = await db.all('SELECT filename FROM book_files WHERE book_id = ?', [id]);
      for (const row of rows) {
        const path = join(UPLOADS_DIR, row.filename);
        if (existsSync(path)) unlinkSync(path);
      }
      await db.run('DELETE FROM book_files WHERE book_id = ?', [id]);
    }
    await db.run(`UPDATE books SET updated_at = ${db.nowExpr()} WHERE id = ?`, [id]);
    const audioFiles = await db.all('SELECT id, filename, original_name, sort_order FROM book_files WHERE book_id = ? ORDER BY sort_order, id', [id]);
    const b = await db.get('SELECT id, title, author, narrator, description, cover_url, cover_filename, duration_seconds, created_at, updated_at FROM books WHERE id = ?', [id]);
    res.json({ ...b, audio_files: audioFiles, audio_filename: audioFiles[0]?.filename || null });
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// POST /api/books/:id/cover — загрузить обложку с ПК
app.post('/api/books/:id/cover', uploadCover.single('cover'), async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    if (!req.file) return res.status(400).json({ error: 'cover is required' });
    const folder = safeFolderName(book.title, id);
    const dir = join(UPLOADS_DIR, folder);
    if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
    const fromPath = join(UPLOADS_DIR, req.file.filename);
    const newFilename = `${folder}/${req.file.filename}`;
    const toPath = join(UPLOADS_DIR, newFilename);
    if (existsSync(fromPath)) renameSync(fromPath, toPath);
    const oldFilename = book.cover_filename;
    if (oldFilename) {
      const oldPath = join(UPLOADS_DIR, oldFilename);
      if (existsSync(oldPath)) unlinkSync(oldPath);
    }
    await db.run(`UPDATE books SET cover_filename = ?, cover_url = NULL, updated_at = ${db.nowExpr()} WHERE id = ?`, [newFilename, id]);
    const updated = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    res.json(updated);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// GET /api/books/:id/cover — отдать картинку обложки
app.get('/api/books/:id/cover', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT cover_filename FROM books WHERE id = ?', [id]);
    if (!book || !book.cover_filename) return res.status(404).json({ error: 'Not found' });
    const filePath = join(UPLOADS_DIR, book.cover_filename);
    if (!existsSync(filePath)) return res.status(404).json({ error: 'File not found' });
    res.sendFile(filePath);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// DELETE /api/books/:id/cover — удалить загруженную обложку
app.delete('/api/books/:id/cover', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT cover_filename FROM books WHERE id = ?', [id]);
    if (!book) return res.status(404).json({ error: 'Not found' });
    if (book.cover_filename) {
      const path = join(UPLOADS_DIR, book.cover_filename);
      if (existsSync(path)) unlinkSync(path);
      await db.run(`UPDATE books SET cover_filename = NULL, updated_at = ${db.nowExpr()} WHERE id = ?`, [id]);
    }
    const updated = await db.get('SELECT * FROM books WHERE id = ?', [id]);
    res.json(updated);
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// DELETE /api/books/:id
app.delete('/api/books/:id', async (req, res) => {
  try {
    const id = Number(req.params.id);
    const book = await db.get('SELECT cover_filename FROM books WHERE id = ?', [id]);
    const fileRows = await db.all('SELECT filename FROM book_files WHERE book_id = ?', [id]);
    for (const row of fileRows) {
      const path = join(UPLOADS_DIR, row.filename);
      if (existsSync(path)) unlinkSync(path);
    }
    await db.run('DELETE FROM book_files WHERE book_id = ?', [id]);
    const textRow = await db.get('SELECT filename FROM book_texts WHERE book_id = ?', [id]);
    if (textRow?.filename) {
      const path = join(UPLOADS_DIR, textRow.filename);
      if (existsSync(path)) unlinkSync(path);
    }
    await db.run('DELETE FROM book_texts WHERE book_id = ?', [id]);
    if (book?.cover_filename) {
      const path = join(UPLOADS_DIR, book.cover_filename);
      if (existsSync(path)) unlinkSync(path);
    }
    const info = await db.run('DELETE FROM books WHERE id = ?', [id]);
    if (info.changes === 0) return res.status(404).json({ error: 'Not found' });
    res.status(204).send();
  } catch (e) {
    res.status(500).json({ error: e.message });
  }
});

// SPA fallback — отдаём index.html для любых не-API путей
app.get('*', (req, res, next) => {
  if (req.path.startsWith('/api/')) return next();
  res.sendFile(join(__dirname, 'public', 'index.html'));
});

/** Миграция: перенос файлов в папки по названию книги */
async function runFileFolderMigration() {
  const allBooks = await db.all('SELECT id, title, cover_filename FROM books');
  for (const book of allBooks) {
    const folder = safeFolderName(book.title, book.id);
    const dir = join(UPLOADS_DIR, folder);
    const files = await db.all('SELECT id, filename FROM book_files WHERE book_id = ?', [book.id]);
    for (const f of files) {
      // Нормализуем: переносим файлы в папку safeFolderName().
      // Также чинит случаи, когда в БД/ФС папка отличается (например "Name /file.mp3" с пробелом).
      const parts = String(f.filename || '').split('/');
      const baseName = parts[parts.length - 1];
      if (!baseName) continue;

      const oldPath = join(UPLOADS_DIR, f.filename);
      const targetFilename = `${folder}/${baseName}`;
      const newPath = join(UPLOADS_DIR, targetFilename);

      // Если уже в правильном месте — ничего не делаем.
      if (f.filename === targetFilename) continue;

      // Если исходного файла нет — пропускаем (не ломаем БД).
      if (!existsSync(oldPath)) continue;

      if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
      try {
        renameSync(oldPath, newPath);
        await db.run('UPDATE book_files SET filename = ? WHERE id = ?', [targetFilename, f.id]);
      } catch (_) {}
    }
    if (book.cover_filename) {
      const coverParts = String(book.cover_filename || '').split('/');
      const coverBase = coverParts[coverParts.length - 1];
      if (coverBase) {
        const coverOldPath = join(UPLOADS_DIR, book.cover_filename);
        const coverTarget = `${folder}/${coverBase}`;
        const coverNewPath = join(UPLOADS_DIR, coverTarget);
        if (book.cover_filename !== coverTarget && existsSync(coverOldPath)) {
          if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
          try {
            renameSync(coverOldPath, coverNewPath);
            await db.run('UPDATE books SET cover_filename = ? WHERE id = ?', [coverTarget, book.id]);
          } catch (_) {}
        }
      }
    }
    const textRow = await db.get('SELECT id, filename FROM book_texts WHERE book_id = ?', [book.id]);
    if (textRow?.filename) {
      const parts = String(textRow.filename || '').split('/');
      const baseName = parts[parts.length - 1];
      if (baseName) {
        const oldPath = join(UPLOADS_DIR, textRow.filename);
        const targetFilename = `${folder}/${baseName}`;
        const newPath = join(UPLOADS_DIR, targetFilename);
        if (textRow.filename !== targetFilename && existsSync(oldPath)) {
          if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
          try {
            renameSync(oldPath, newPath);
            await db.run('UPDATE book_texts SET filename = ? WHERE id = ?', [targetFilename, textRow.id]);
          } catch (_) {}
        }
      }
    }
  }
}

async function start() {
  await db.init();
  await runFileFolderMigration();
  app.listen(PORT, () => {
    console.log(`Каталог аудиокниг: http://localhost:${PORT} (БД: ${db.isPg() ? 'PostgreSQL' : 'SQLite'})`);
  });
}

start().catch((err) => {
  console.error('Ошибка запуска:', err);
  process.exit(1);
});
