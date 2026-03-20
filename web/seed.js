import Database from 'better-sqlite3';
import { fileURLToPath } from 'url';
import { dirname, join } from 'path';

const __dirname = dirname(fileURLToPath(import.meta.url));
const db = new Database(join(__dirname, 'catalog.db'));

db.exec(`
  CREATE TABLE IF NOT EXISTS books (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    title TEXT NOT NULL,
    author TEXT NOT NULL,
    description TEXT,
    cover_url TEXT,
    duration_seconds INTEGER,
    created_at TEXT DEFAULT (datetime('now')),
    updated_at TEXT DEFAULT (datetime('now'))
  )
`);

const insert = db.prepare(`
  INSERT INTO books (title, author, description, cover_url, duration_seconds)
  VALUES (?, ?, ?, ?, ?)
`);

const testBooks = [
  {
    title: 'Мастер и Маргарита',
    author: 'Михаил Булгаков',
    description: 'Роман о визите дьявола в Москву 1930-х годов, любви Мастера и Маргариты и вечных вопросах добра и зла.',
    cover_url: '',
    duration_seconds: 72000,
  },
  {
    title: 'Преступление и наказание',
    author: 'Фёдор Достоевский',
    description: 'Роман о бывшем студенте Раскольникове, совершившем убийство и переживающем муки совести.',
    cover_url: '',
    duration_seconds: 86400,
  },
  {
    title: 'Война и мир',
    author: 'Лев Толстой',
    description: 'Эпопея о русском обществе в эпоху войн против Наполеона (1805–1812).',
    cover_url: '',
    duration_seconds: 216000,
  },
  {
    title: 'Сто лет одиночества',
    author: 'Габриэль Гарсиа Маркес',
    description: 'История рода Буэндиа и магический реализм колумбийского городка Макондо.',
    cover_url: '',
    duration_seconds: 46800,
  },
  {
    title: '1984',
    author: 'Джордж Оруэлл',
    description: 'Антиутопия о тоталитарном обществе под контролем Большого Брата.',
    cover_url: '',
    duration_seconds: 32400,
  },
  {
    title: 'Маленький принц',
    author: 'Антуан де Сент-Экзюпери',
    description: 'Философская сказка о принце с далёкой планеты и его встречах на Земле.',
    cover_url: '',
    duration_seconds: 5400,
  },
  {
    title: 'Гарри Поттер и философский камень',
    author: 'Джоан Роулинг',
    description: 'Первая книга серии о мальчике-волшебнике Гарри Поттере.',
    cover_url: '',
    duration_seconds: 32400,
  },
  {
    title: 'Убить пересмешника',
    author: 'Харпер Ли',
    description: 'Роман о расовой несправедливости в американском Юге, глазами девочки Скаут.',
    cover_url: '',
    duration_seconds: 37800,
  },
  {
    title: 'Анна Каренина',
    author: 'Лев Толстой',
    description: 'Роман о трагической любви Анны Карениной и жизни дворянских семей в России.',
    cover_url: '',
    duration_seconds: 93600,
  },
  {
    title: 'Двенадцать стульев',
    author: 'Ильф и Петров',
    description: 'Сатирический роман о поисках бриллиантов, спрятанных в одном из двенадцати стульев.',
    cover_url: '',
    duration_seconds: 28800,
  },
];

const count = db.prepare('SELECT COUNT(*) as n FROM books').get();
if (count.n > 0) {
  console.log(`В каталоге уже есть ${count.n} книг(и). Добавить тестовые? (y/n)`);
  process.stdin.setEncoding('utf8');
  process.stdin.on('data', (chunk) => {
    if (chunk.trim().toLowerCase() === 'y' || chunk.trim().toLowerCase() === 'д') {
      runSeed();
    } else {
      console.log('Отменено.');
      db.close();
    }
    process.exit(0);
  });
} else {
  runSeed();
  process.exit(0);
}

function runSeed() {
  const insertMany = db.transaction((books) => {
    for (const b of books) {
      insert.run(b.title, b.author, b.description || null, b.cover_url || null, b.duration_seconds ?? null);
    }
  });
  insertMany(testBooks);
  console.log(`Добавлено тестовых книг: ${testBooks.length}`);
  db.close();
}
