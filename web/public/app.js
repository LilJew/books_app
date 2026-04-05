const API = '/api/books';

const $ = (sel, el = document) => el.querySelector(sel);
const $$ = (sel, el = document) => el.querySelectorAll(sel);

const pageList = $('#page-list');
const pageAdd = $('#page-add');
const pageCard = $('#page-card');
const pageEdit = $('#page-edit');
const bookList = $('#book-list');
const booksCount = $('#books-count');
const emptyState = $('#empty-state');
const searchEmpty = $('#search-empty');
const searchInput = $('#search-input');
const formBook = $('#form-book');
const formEdit = $('#form-edit');
const btnDelete = $('#btn-delete');
// Player elements
const audioPlayerEl = $('#audio-player');
const playerPrevBtn = $('#player-prev');
const playerPlayBtn = $('#player-play');
const playerNextBtn = $('#player-next');
const playerTitleEl = $('#player-chapter-title');
const playerCurrentEl = $('#player-current');
const playerDurationEl = $('#player-duration');
const playerProgressEl = $('#player-progress');
const playerTracksEl = $('#player-tracks');
const bookTextsBlock = $('#book-texts-block');
const bookTextsListEl = $('#book-texts-list');
const bookTextReader = $('#book-text-reader');
const bookTextReaderContent = $('#book-text-reader-content');
const editProgressEl = $('#edit-progress');
const editProgressText = $('#edit-progress-text');
const editProgressFill = $('#edit-progress-fill');

let playerAudio = null;
let playerPlaylist = [];
let playerBookId = null;
let playerIndex = 0;
let playerManualSeek = false;

function showPage(id) {
  $$('.page').forEach(p => p.classList.remove('active'));
  $$('.nav-link').forEach(l => l.classList.toggle('active', l.dataset.page === id));
  const page = $(`#page-${id}`);
  if (page) page.classList.add('active');
}

function formatDuration(seconds) {
  if (seconds == null || seconds <= 0) return '—';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  if (h > 0) return `${h} ч ${m} мин`;
  return `${m} мин`;
}

function getCoverUrl(book) {
  if (book.cover_filename) return `${API}/${book.id}/cover`;
  return book.cover_url || null;
}

/** Предпросмотр обложки: URL или локальный файл */
function bindCoverPreview({ urlInput, fileInput, wrap, img }) {
  if (!wrap || !img) {
    return { sync() {}, hide() {}, setFromBook() {} };
  }
  let objectUrl = null;
  function revoke() {
    if (objectUrl) {
      URL.revokeObjectURL(objectUrl);
      objectUrl = null;
    }
  }
  function hide() {
    wrap.hidden = true;
    img.removeAttribute('src');
    revoke();
  }
  function showSrc(src) {
    img.onerror = () => hide();
    img.onload = () => { wrap.hidden = false; };
    img.src = src;
  }
  function sync() {
    if (fileInput?.files?.length) {
      revoke();
      objectUrl = URL.createObjectURL(fileInput.files[0]);
      showSrc(objectUrl);
      return;
    }
    revoke();
    const v = (urlInput?.value || '').trim();
    if (v && /^https?:\/\//i.test(v)) showSrc(v);
    else hide();
  }
  urlInput?.addEventListener('input', () => {
    if (!fileInput?.files?.length) sync();
  });
  fileInput?.addEventListener('change', sync);
  return {
    sync,
    hide,
    /** Только для формы редактирования: обложка с сервера */
    setFromBook(book) {
      revoke();
      if (fileInput) fileInput.value = '';
      const u = getCoverUrl(book);
      if (u) showSrc(u);
      else sync();
    },
  };
}

let addCoverPreview;
let batchCoverPreview;
let editCoverPreview;

addCoverPreview = bindCoverPreview({
  urlInput: formBook?.querySelector('[name="cover_url"]'),
  fileInput: formBook?.querySelector('[name="cover_file"]'),
  wrap: $('#add-cover-preview-wrap'),
  img: $('#add-cover-preview'),
});
editCoverPreview = bindCoverPreview({
  urlInput: formEdit?.querySelector('[name="cover_url"]'),
  fileInput: formEdit?.querySelector('input[name="cover_file"]'),
  wrap: $('#edit-cover-preview-wrap'),
  img: $('#edit-cover-preview'),
});

function renderBook(book) {
  const li = document.createElement('li');
  li.className = 'book-card';
  li.dataset.id = book.id;
  li.setAttribute('role', 'button');
  li.setAttribute('tabindex', '0');
  li.setAttribute('aria-label', `Книга: ${escapeHtml(book.title)}, автор ${escapeHtml(book.author)}. Нажмите, чтобы открыть карточку.`);
  const coverUrl = getCoverUrl(book);
  const cover = coverUrl
    ? `<img class="book-cover" src="${escapeHtml(coverUrl)}" alt="" loading="lazy" onerror="this.classList.add('placeholder'); this.alt=''; this.src=''; this.textContent='📖'">`
    : '<div class="book-cover placeholder">📖</div>';
  li.innerHTML = `
    ${cover}
    <div class="book-info">
      <h3 class="book-title">${escapeHtml(book.title)}</h3>
      <p class="book-author">${escapeHtml(book.author)}</p>
      ${book.narrator && book.narrator.trim() ? `<p class="book-narrator">Чтец: ${escapeHtml(book.narrator.trim())}</p>` : ''}
      ${book.duration_seconds ? `<p class="book-meta">${formatDuration(book.duration_seconds)}</p>` : ''}
    </div>
    <div class="book-actions">
      <button type="button" class="btn secondary small" data-action="edit" data-id="${book.id}">Изменить</button>
    </div>
  `;
  function openBookCardView(e) {
    if (e.target.closest('.book-actions')) return;
    e.preventDefault();
    openBookCard(book.id);
  }
  li.addEventListener('click', openBookCardView);
  li.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      openBookCardView(e);
    }
  });
  li.querySelector('[data-action="edit"]').addEventListener('click', (e) => {
    e.preventDefault();
    e.stopPropagation();
    openEdit(book.id);
  });
  return li;
}

function escapeHtml(s) {
  const div = document.createElement('div');
  div.textContent = s;
  return div.innerHTML;
}

let allBooks = [];

function filterAndRenderBooks() {
  const q = (searchInput?.value || '').trim().toLowerCase();
  const filtered = q === '' ? allBooks : allBooks.filter(b =>
    (b.title || '').toLowerCase().includes(q) ||
    (b.author || '').toLowerCase().includes(q) ||
    (b.narrator || '').toLowerCase().includes(q)
  );
  bookList.innerHTML = '';
  filtered.forEach(book => bookList.appendChild(renderBook(book)));
  booksCount.textContent = allBooks.length === 0 ? 'Нет книг' : filtered.length === allBooks.length ? `Книг: ${allBooks.length}` : `Найдено: ${filtered.length} из ${allBooks.length}`;
  emptyState.style.display = allBooks.length === 0 ? 'block' : 'none';
  if (searchEmpty) searchEmpty.style.display = allBooks.length > 0 && filtered.length === 0 ? 'block' : 'none';
}

async function loadBooks() {
  try {
    const res = await fetch(API);
    if (!res.ok) throw new Error(res.statusText);
    allBooks = await res.json();
    filterAndRenderBooks();
  } catch (e) {
    booksCount.textContent = 'Ошибка загрузки';
    allBooks = [];
    emptyState.style.display = 'block';
    if (searchEmpty) searchEmpty.style.display = 'none';
    emptyState.innerHTML = `
      <div class="empty-icon" aria-hidden="true">⚠️</div>
      <p>Не удалось загрузить каталог: ${escapeHtml(e.message)}</p>
    `;
    toast('Ошибка загрузки каталога');
  }
}

/** Строка «Цикл» и список книг того же цикла (GET /api/books/cycles). */
async function setupBookDetailCycle(book) {
  const cycleEl = $('#book-detail-cycle');
  const siblingsBlock = $('#book-detail-cycle-siblings');
  const siblingsList = $('#cycle-siblings-list');
  const cycleName = String(book.cycle_name ?? book.cycleName ?? '').trim();
  if (!cycleName) {
    if (cycleEl) {
      cycleEl.textContent = 'Цикл не указан — задайте название и порядок в «Изменить».';
      cycleEl.classList.add('book-detail-cycle--empty');
      cycleEl.hidden = false;
    }
    if (siblingsBlock) siblingsBlock.hidden = true;
    if (siblingsList) siblingsList.innerHTML = '';
    return;
  }
  let line = `Цикл: ${cycleName}`;
  const ord = book.cycle_order ?? book.cycleOrder;
  if (ord != null && ord !== '') {
    line += ` · № ${ord}`;
  }
  if (cycleEl) {
    cycleEl.textContent = line;
    cycleEl.classList.remove('book-detail-cycle--empty');
    cycleEl.hidden = false;
  }
  if (!siblingsBlock || !siblingsList) return;
  try {
    const res = await fetch(`${API}/cycles`);
    if (!res.ok) throw new Error('cycles');
    const data = await res.json();
    const cycles = data.cycles || [];
    const group = cycles.find(c => (c.cycle_name || '').trim() === cycleName)
      || cycles.find(c => (c.cycle_name || '').trim().toLowerCase() === cycleName.toLowerCase());
    const books = group?.books || [];
    if (books.length === 0) {
      siblingsBlock.hidden = true;
      siblingsList.innerHTML = '';
      return;
    }
    if (books.length === 1) {
      siblingsList.innerHTML = '';
      const b = books[0];
      const li = document.createElement('li');
      li.className = 'cycle-sibling cycle-sibling-current';
      const orderPart =
        b.cycle_order != null && b.cycle_order !== '' ? ` · №${b.cycle_order}` : '';
      li.innerHTML = `<span class="cycle-sibling-inner"><strong>${escapeHtml(b.title)}</strong><span class="cycle-sibling-meta">${escapeHtml(orderPart)}</span></span>`;
      siblingsList.appendChild(li);
      siblingsBlock.hidden = false;
      return;
    }
    siblingsList.innerHTML = '';
    for (const b of books) {
      const li = document.createElement('li');
      li.className = `cycle-sibling${b.id === book.id ? ' cycle-sibling-current' : ''}`;
      const orderPart =
        b.cycle_order != null && b.cycle_order !== '' ? ` · №${b.cycle_order}` : '';
      if (b.id === book.id) {
        li.innerHTML = `<span class="cycle-sibling-inner"><strong>${escapeHtml(b.title)}</strong><span class="cycle-sibling-meta">${escapeHtml(orderPart)}</span></span>`;
      } else {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'cycle-sibling-btn';
        btn.innerHTML = `<span class="cycle-sibling-inner"><span>${escapeHtml(b.title)}</span><span class="cycle-sibling-meta">${escapeHtml(orderPart)}</span></span>`;
        btn.addEventListener('click', () => openBookCard(b.id));
        li.appendChild(btn);
      }
      siblingsList.appendChild(li);
    }
    siblingsBlock.hidden = false;
  } catch (_) {
    siblingsBlock.hidden = true;
    siblingsList.innerHTML = '';
  }
}

function openBookCard(id) {
  fetch(`${API}/${id}`)
    .then(r => r.ok ? r.json() : Promise.reject(new Error('Not found')))
    .then(async (book) => {
      $('#book-detail-title').textContent = book.title;
      $('#book-detail-author').textContent = book.author;
      const narratorEl = $('#book-detail-narrator');
      if (narratorEl) {
        if (book.narrator && book.narrator.trim()) {
          narratorEl.textContent = `Чтец: ${book.narrator.trim()}`;
          narratorEl.style.display = '';
        } else {
          narratorEl.textContent = '';
          narratorEl.style.display = 'none';
        }
      }
      $('#book-detail-meta').textContent = book.duration_seconds ? formatDuration(book.duration_seconds) : '';
      $('#book-detail-meta').style.display = book.duration_seconds ? '' : 'none';
      const audioFilesRaw = book.audio_files || (book.audio_filename ? [{ id: null, original_name: book.audio_filename }] : []);
      const audioFiles = audioFilesRaw.slice().sort((a, b) => {
        const an = (a.original_name || '').toLowerCase();
        const bn = (b.original_name || '').toLowerCase();
        return an.localeCompare(bn, undefined, { numeric: true, sensitivity: 'base' });
      });
      if (audioFiles.length) {
        setupAudioPlayer(book, audioFiles);
      } else {
        if (audioPlayerEl) audioPlayerEl.style.display = 'none';
      }
      const descEl = $('#book-detail-description');
      if (book.description && book.description.trim()) {
        descEl.textContent = book.description.trim();
        descEl.style.display = '';
      } else {
        descEl.style.display = 'none';
      }
      const coverEl = $('#book-detail-cover');
      coverEl.innerHTML = '';
      const coverUrl = getCoverUrl(book);
      if (coverUrl) {
        const img = document.createElement('img');
        img.src = coverUrl;
        img.alt = '';
        img.loading = 'lazy';
        img.onerror = () => { img.remove(); coverEl.classList.add('placeholder'); coverEl.textContent = '📖'; };
        coverEl.appendChild(img);
        coverEl.classList.remove('placeholder');
      } else {
        coverEl.classList.add('placeholder');
        coverEl.textContent = '📖';
      }
      $('#btn-card-edit').dataset.id = book.id;

      // Текстовые версии
      if (bookTextsBlock && bookTextsListEl) {
        const textFiles = Array.isArray(book.text_files) ? book.text_files : [];
        bookTextsListEl.innerHTML = '';
        if (textFiles.length) {
          for (const tf of textFiles) {
            const name = (tf.original_name || (tf.filename || '').split('/').pop() || 'text').trim();
            const ext = (name.split('.').pop() || '').toLowerCase();
            const canReadInline = tf.id && ['txt', 'md', 'html', 'htm'].includes(ext);
            const row = document.createElement('div');
            row.className = 'book-text-item';
            row.innerHTML = `
              <div class="book-text-item-title">${escapeHtml(name)}</div>
              <div class="book-text-item-actions">
                ${canReadInline ? `<button type="button" class="btn secondary small" data-action="read" data-id="${tf.id}">Читать</button>` : ''}
                ${tf.id ? `<a class="btn secondary small" href="${API}/${book.id}/text/${tf.id}" target="_blank" rel="noopener">Скачать</a>` : `<a class="btn secondary small" href="${API}/${book.id}/text" target="_blank" rel="noopener">Скачать</a>`}
              </div>
            `;
            row.querySelectorAll('[data-action="read"]').forEach(btn => {
              btn.addEventListener('click', async () => {
                const textId = btn.dataset.id;
                try {
                  const res = await fetch(`${API}/${book.id}/text/${textId}/content`);
                  if (!res.ok) throw new Error('Не удалось загрузить текст');
                  const txt = await res.text();
                  if (bookTextReader && bookTextReaderContent) {
                    bookTextReader.style.display = '';
                    bookTextReader.open = true;
                    bookTextReaderContent.textContent = txt;
                  }
                } catch (_) {
                  toast('Не удалось открыть текст');
                }
              });
            });
            bookTextsListEl.appendChild(row);
          }
          bookTextsBlock.style.display = '';
        } else {
          bookTextsBlock.style.display = '';
          const empty = document.createElement('div');
          empty.className = 'book-text-item';
          empty.innerHTML = `<div class="book-text-item-title">Нет текстовых версий</div>`;
          bookTextsListEl.appendChild(empty);
        }
      }
      try {
        await setupBookDetailCycle(book);
      } catch (e) {
        console.error('setupBookDetailCycle', e);
      }
      showPage('card');
    })
    .catch(() => toast('Книга не найдена'));
}

let editRemoveFile = false;
let editRemoveCover = false;

function formatTime(seconds) {
  if (!isFinite(seconds) || seconds < 0) return '0:00';
  const m = Math.floor(seconds / 60);
  const s = Math.floor(seconds % 60);
  return `${m}:${s.toString().padStart(2, '0')}`;
}

function setupAudioPlayer(book, audioFiles) {
  if (!audioPlayerEl || !playerProgressEl) return;
  if (!audioFiles.length) {
    audioPlayerEl.style.display = 'none';
    return;
  }
  playerBookId = book.id;
  playerPlaylist = audioFiles;
  playerIndex = 0;
  if (!playerAudio) {
    playerAudio = new Audio();
    playerAudio.addEventListener('timeupdate', () => {
      if (!playerProgressEl || playerManualSeek) return;
      const cur = playerAudio.currentTime || 0;
      const dur = playerAudio.duration || 0;
      playerCurrentEl.textContent = formatTime(cur);
      if (dur > 0) {
        playerProgressEl.value = String(Math.round((cur / dur) * 100));
        playerDurationEl.textContent = formatTime(dur);
      }
    });
    playerAudio.addEventListener('ended', () => {
      playNextTrack();
    });
  }
  renderPlayerTracks();
  loadTrack(playerIndex, false);
  audioPlayerEl.style.display = 'block';
}

function renderPlayerTracks() {
  if (!playerTracksEl) return;
  playerTracksEl.innerHTML = playerPlaylist.map((f, i) => {
    const label = (f.original_name || `Глава ${i + 1}`).replace(/^book_\d+_\d+_/, '');
    return `
      <li class="audio-player-track${i === playerIndex ? ' active' : ''}" data-idx="${i}">
        <span class="audio-player-track-index">${i + 1}.</span>
        <span class="audio-player-track-title">${escapeHtml(label)}</span>
      </li>
    `;
  }).join('');
  playerTracksEl.querySelectorAll('.audio-player-track').forEach(el => {
    el.addEventListener('click', () => {
      const idx = Number(el.dataset.idx);
      if (!Number.isNaN(idx)) {
        loadTrack(idx, true);
      }
    });
  });
}

function getTrackSrc(idx) {
  const f = playerPlaylist[idx];
  if (!f) return null;
  return f.id ? `${API}/${playerBookId}/file/${f.id}` : `${API}/${playerBookId}/file`;
}

function loadTrack(idx, autoplay) {
  if (!playerAudio) return;
  if (idx < 0 || idx >= playerPlaylist.length) return;
  playerIndex = idx;
  const src = getTrackSrc(idx);
  if (!src) return;
  playerAudio.src = src;
  playerAudio.currentTime = 0;
  playerProgressEl.value = '0';
  playerCurrentEl.textContent = '0:00';
  playerDurationEl.textContent = '0:00';
  const label = (playerPlaylist[idx].original_name || `Глава ${idx + 1}`).replace(/^book_\d+_\d+_/, '');
  playerTitleEl.textContent = label;
  renderPlayerTracks();
  if (autoplay) {
    playerAudio.play().then(() => {
      playerPlayBtn.textContent = '⏸';
    }).catch(() => {});
  } else {
    playerPlayBtn.textContent = '▶';
  }
}

function playNextTrack() {
  const next = playerIndex + 1;
  if (next < playerPlaylist.length) {
    loadTrack(next, true);
  } else {
    playerAudio.pause();
    playerPlayBtn.textContent = '▶';
  }
}

function playPrevTrack() {
  const prev = playerIndex - 1;
  if (prev >= 0) {
    loadTrack(prev, true);
  } else {
    playerAudio.currentTime = 0;
  }
}

function openEdit(id) {
  editRemoveFile = false;
  editRemoveCover = false;
  fetch(`${API}/${id}`)
    .then(r => r.ok ? r.json() : Promise.reject(new Error('Not found')))
    .then(book => {
      formEdit.querySelector('[name="id"]').value = book.id;
      formEdit.querySelector('[name="title"]').value = book.title;
      formEdit.querySelector('[name="author"]').value = book.author;
      formEdit.querySelector('[name="narrator"]').value = book.narrator || '';
      formEdit.querySelector('[name="description"]').value = book.description || '';
      formEdit.querySelector('[name="cover_url"]').value = book.cover_url || '';
      formEdit.querySelector('[name="duration_seconds"]').value = book.duration_seconds ?? '';
      const currentCoverEl = $('#edit-current-cover');
      const removeCoverBtn = $('#btn-remove-cover');
      const coverFileInput = formEdit.querySelector('input[name="cover_file"]');
      if (book.cover_filename) {
        currentCoverEl.textContent = 'Загружена обложка с ПК';
        currentCoverEl.style.display = '';
        removeCoverBtn.style.display = 'inline-flex';
      } else if (book.cover_url) {
        currentCoverEl.textContent = '';
        currentCoverEl.style.display = 'none';
        removeCoverBtn.style.display = 'none';
      } else {
        currentCoverEl.textContent = '';
        currentCoverEl.style.display = 'none';
        removeCoverBtn.style.display = 'none';
      }
      if (coverFileInput) coverFileInput.value = '';
      const currentFileEl = $('#edit-current-file');
      const removeBtn = $('#btn-remove-file');
      const fileInput = formEdit.querySelector('input[name="audio_file"]');
      const fileCount = book.audio_files?.length ?? (book.audio_filename ? 1 : 0);
      if (fileCount > 0) {
        currentFileEl.textContent = fileCount === 1 ? 'Файл: ' + (book.audio_files?.[0]?.original_name || book.audio_filename || '').replace(/^book_\d+_\d+_/, '') : `Файлов: ${fileCount}`;
        currentFileEl.style.display = '';
        removeBtn.style.display = 'inline-flex';
        removeBtn.textContent = fileCount > 1 ? 'Удалить все файлы' : 'Удалить файл';
      } else {
        currentFileEl.textContent = '';
        currentFileEl.style.display = 'none';
        removeBtn.style.display = 'none';
      }
      if (fileInput) fileInput.value = '';

      const currentTextsEl = $('#edit-current-texts');
      const textCount = Array.isArray(book.text_files) ? book.text_files.length : (book.text_files_count ?? 0);
      if (currentTextsEl) {
        if (textCount > 0) {
          currentTextsEl.textContent = textCount === 1 ? 'Текст: 1 файл' : `Текстов: ${textCount}`;
          currentTextsEl.style.display = '';
        } else {
          currentTextsEl.textContent = '';
          currentTextsEl.style.display = 'none';
        }
      }
      const textInput = formEdit.querySelector('input[name="text_files"]');
      if (textInput) textInput.value = '';
      editCoverPreview?.setFromBook(book);
      showPage('edit');
    })
    .catch(() => toast('Книга не найдена'));
}

function toast(message) {
  let el = $('.toast');
  if (!el) {
    el = document.createElement('div');
    el.className = 'toast';
    document.body.appendChild(el);
  }
  el.textContent = message;
  el.classList.add('show');
  clearTimeout(el._t);
  el._t = setTimeout(() => el.classList.remove('show'), 3000);
}

formBook.addEventListener('submit', async (e) => {
  e.preventDefault();
  const fd = new FormData(formBook);
  const body = {
    title: fd.get('title').trim(),
    author: fd.get('author').trim(),
    narrator: fd.get('narrator')?.trim() || null,
    cycle_name: fd.get('cycle_name')?.trim() || null,
    cycle_order: fd.get('cycle_order') ? parseInt(fd.get('cycle_order'), 10) : null,
    description: fd.get('description')?.trim() || null,
    cover_url: fd.get('cover_url')?.trim() || null,
    duration_seconds: fd.get('duration_seconds') ? parseInt(fd.get('duration_seconds'), 10) : null,
  };
  try {
    const res = await fetch(API, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!res.ok) throw new Error((await res.json()).error || res.statusText);
    const book = await res.json();
    const coverInput = formBook.querySelector('input[name="cover_file"]');
    if (coverInput?.files?.length) {
      const form = new FormData();
      form.append('cover', coverInput.files[0]);
      const coverRes = await fetch(`${API}/${book.id}/cover`, { method: 'POST', body: form });
      if (!coverRes.ok) toast('Книга добавлена, но не удалось загрузить обложку');
    }
    const fileInput = formBook.querySelector('input[name="audio_file"]');
    if (fileInput?.files?.length) {
      const form = new FormData();
      form.append('file', fileInput.files[0]);
      const uploadRes = await fetch(`${API}/${book.id}/file`, { method: 'POST', body: form });
      if (!uploadRes.ok) toast('Книга добавлена, но не удалось загрузить файл');
    }
    toast('Книга добавлена');
    formBook.reset();
    addCoverPreview?.hide();
    showPage('list');
    await loadBooks();
  } catch (err) {
    toast(err.message || 'Ошибка сохранения');
  }
});

formEdit.addEventListener('submit', async (e) => {
  e.preventDefault();
  const id = formEdit.querySelector('[name="id"]').value;
  const fd = new FormData(formEdit);
  const body = {
    title: fd.get('title').trim(),
    author: fd.get('author').trim(),
    narrator: fd.get('narrator')?.trim() || null,
    cycle_name: fd.get('cycle_name')?.trim() || null,
    cycle_order: fd.get('cycle_order') ? parseInt(fd.get('cycle_order'), 10) : null,
    description: fd.get('description')?.trim() || null,
    cover_url: fd.get('cover_url')?.trim() || null,
    duration_seconds: fd.get('duration_seconds') ? parseInt(fd.get('duration_seconds'), 10) : null,
  };
  try {
    const setEditProgress = (done, total, label) => {
      if (!editProgressEl || !editProgressText || !editProgressFill) return;
      if (total <= 0) {
        editProgressEl.style.display = 'none';
        return;
      }
      editProgressEl.style.display = '';
      editProgressText.textContent = label ? `${label} (${done} из ${total})` : `Файлов: ${done} из ${total}`;
      const pct = Math.max(0, Math.min(100, Math.round((done / total) * 100)));
      editProgressFill.style.width = `${pct}%`;
    };

    const audioInputForCount = formEdit.querySelector('input[name="audio_file"]');
    const textInputForCount = formEdit.querySelector('input[name="text_files"]');
    const audioCount = audioInputForCount?.files?.length ? audioInputForCount.files.length : 0;
    const textCount = textInputForCount?.files?.length ? textInputForCount.files.length : 0;
    const totalFiles = audioCount + textCount;
    let uploaded = 0;
    setEditProgress(0, totalFiles, null);

    const res = await fetch(`${API}/${id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!res.ok) throw new Error((await res.json()).error || res.statusText);
    if (editRemoveCover) {
      await fetch(`${API}/${id}/cover`, { method: 'DELETE' });
    }
    const coverInput = formEdit.querySelector('input[name="cover_file"]');
    if (coverInput?.files?.length) {
      const form = new FormData();
      form.append('cover', coverInput.files[0]);
      const coverRes = await fetch(`${API}/${id}/cover`, { method: 'POST', body: form });
      if (!coverRes.ok) toast('Изменения сохранены, но не удалось загрузить обложку');
    }
    if (editRemoveFile) {
      await fetch(`${API}/${id}/file`, { method: 'DELETE' });
    }
    const fileInput = formEdit.querySelector('input[name="audio_file"]');
    if (fileInput?.files?.length) {
      const audioList = Array.from(fileInput.files);
      for (let i = 0; i < audioList.length; i++) {
        const af = audioList[i];
        setEditProgress(uploaded, totalFiles, `Аудио: ${af.name}`);
        const form = new FormData();
        form.append('file', af);
        const uploadRes = await fetch(`${API}/${id}/file`, { method: 'POST', body: form });
        if (!uploadRes.ok) toast(`Не удалось загрузить аудио: ${af.name}`);
        uploaded++;
        setEditProgress(uploaded, totalFiles, null);
      }
    }

    const textInput = formEdit.querySelector('input[name="text_files"]');
    if (textInput?.files?.length) {
      const textList = Array.from(textInput.files);
      for (let i = 0; i < textList.length; i++) {
        const tf = textList[i];
        setEditProgress(uploaded, totalFiles, `Текст: ${tf.name}`);
        const form = new FormData();
        form.append('file', tf);
        const textRes = await fetch(`${API}/${id}/text`, { method: 'POST', body: form });
        if (!textRes.ok) toast(`Не удалось загрузить текст: ${tf.name}`);
        uploaded++;
        setEditProgress(uploaded, totalFiles, null);
      }
    }
    setEditProgress(totalFiles, totalFiles, null);
    toast('Изменения сохранены');
    showPage('list');
    await loadBooks();
  } catch (err) {
    toast(err.message || 'Ошибка сохранения');
  } finally {
    if (editProgressEl) editProgressEl.style.display = 'none';
  }
});

btnDelete.addEventListener('click', async () => {
  if (!confirm('Удалить эту книгу из каталога?')) return;
  const id = formEdit.querySelector('[name="id"]').value;
  try {
    const res = await fetch(`${API}/${id}`, { method: 'DELETE' });
    if (!res.ok) throw new Error(res.statusText);
    toast('Книга удалена');
    showPage('list');
    await loadBooks();
  } catch (err) {
    toast('Ошибка удаления');
  }
});

$$('.nav-link').forEach(link => {
  link.addEventListener('click', (e) => {
    const page = link.dataset.page;
    if (!page) return;
    e.preventDefault();
    showPage(page);
    if (page === 'list') loadBooks().catch(() => {});
    if (page === 'duplicates') loadDuplicates().catch(() => {});
  });
});

// Страница дубликатов
const duplicatesContent = $('#duplicates-content');
const btnDeduplicate = $('#btn-deduplicate');

async function loadDuplicates() {
  if (!duplicatesContent) return;
  duplicatesContent.innerHTML = '<p class="duplicates-loading">Загрузка…</p>';
  if (btnDeduplicate) btnDeduplicate.disabled = true;
  try {
    const res = await fetch(`${API}/duplicates`);
    if (!res.ok) throw new Error(res.statusText);
    const data = await res.json();
    if (data.groups.length === 0) {
      duplicatesContent.innerHTML = '<p class="duplicates-empty">Дубликатов не найдено.</p>';
      return;
    }
    let html = `<p class="duplicates-summary">Найдено дубликатов: <strong>${data.totalDuplicateBooks}</strong> книг(и) в <strong>${data.groups.length}</strong> группах.</p><ul class="duplicates-list">`;
    for (const g of data.groups) {
      const parts = g.key.split('\n');
      const title = parts[0] || '';
      const author = parts[1] || '';
      const keep = g.books.find(b => b.id === g.keepId);
      html += `<li class="duplicates-group"><strong>«${escapeHtml(title)}» — ${escapeHtml(author)}</strong><ul>`;
      html += `<li class="duplicate-keep">Оставляем: id ${keep.id} (файлов: ${keep.audio_files_count || 0})</li>`;
      for (const b of g.books.filter(b => b.id !== g.keepId)) {
        html += `<li class="duplicate-remove">Удалить: id ${b.id} — «${escapeHtml(b.title)}» (файлов: ${b.audio_files_count || 0})</li>`;
      }
      html += '</ul></li>';
    }
    html += '</ul>';
    duplicatesContent.innerHTML = html;
    if (btnDeduplicate) btnDeduplicate.disabled = false;
  } catch (e) {
    duplicatesContent.innerHTML = `<p class="duplicates-error">Ошибка: ${escapeHtml(e.message)}</p>`;
  }
}

btnDeduplicate?.addEventListener('click', async () => {
  if (!confirm('Удалить все найденные дубликаты? Оставшиеся книги не изменятся.')) return;
  btnDeduplicate.disabled = true;
  try {
    const res = await fetch(`${API}/deduplicate`, { method: 'POST' });
    if (!res.ok) throw new Error((await res.json()).error || res.statusText);
    const data = await res.json();
    toast(data.message || `Удалено: ${data.removed}`);
    loadDuplicates();
    loadBooks().catch(() => {});
  } catch (e) {
    toast(e.message || 'Ошибка удаления дубликатов');
    btnDeduplicate.disabled = false;
  }
});

// Пакетная загрузка для одной книги: создаём книгу, затем по очереди добавляем MP3
const batchFiles = $('#batch-files');
const batchTitle = $('#batch-title');
const batchAuthor = $('#batch-author');
const batchNarrator = $('#batch-narrator');
const batchCycleName = $('#batch-cycle-name');
const batchCycleOrder = $('#batch-cycle-order');
const batchDescription = $('#batch-description');
const batchCoverUrl = $('#batch-cover-url');
const batchCoverFile = $('#batch-cover-file');
batchCoverPreview = bindCoverPreview({
  urlInput: batchCoverUrl,
  fileInput: batchCoverFile,
  wrap: $('#batch-cover-preview-wrap'),
  img: $('#batch-cover-preview'),
});
const batchTextFiles = $('#batch-text-files');
const batchProgress = $('#batch-progress');
const batchProgressText = $('#batch-progress-text');
const batchProgressFill = $('#batch-progress-fill');
const batchErrors = $('#batch-errors');
const btnBatchStart = $('#btn-batch-start');

$('#btn-batch-start')?.addEventListener('click', async () => {
  const title = (batchTitle?.value || '').trim();
  if (!title) {
    toast('Введите название книги');
    return;
  }
  const author = (batchAuthor?.value || 'Неизвестный').trim() || 'Неизвестный';
  const files = batchFiles?.files;
  if (!files?.length) {
    toast('Выберите один или несколько MP3-файлов');
    return;
  }
  const fileList = Array.from(files)
    .filter(f => /\.(mp3|m4a|m4b)$/i.test(f.name) || f.type.startsWith('audio/'))
    .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }));
  if (!fileList.length) {
    toast('Нет подходящих аудиофайлов (MP3, M4A, M4B)');
    return;
  }
  const coverUrl = (batchCoverUrl?.value || '').trim() || null;
  const narrator = (batchNarrator?.value || '').trim() || null;
  const description = (batchDescription?.value || '').trim() || null;
  const cycle_name = (batchCycleName?.value || '').trim() || null;
  const cycleOrderRaw = (batchCycleOrder?.value || '').trim();
  let cycle_order = null;
  if (cycleOrderRaw !== '') {
    const n = parseInt(cycleOrderRaw, 10);
    cycle_order = Number.isFinite(n) ? n : null;
  }

  btnBatchStart.disabled = true;
  batchProgress.style.display = 'block';
  batchProgressText.textContent = `Файлов: 0 из ${fileList.length}`;
  batchProgressFill.style.width = '0%';
  batchErrors.innerHTML = '';
  let bookId = null;
  const errors = [];
  try {
    const createRes = await fetch(API, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        title,
        author,
        narrator,
        description,
        cover_url: coverUrl,
        duration_seconds: null,
        cycle_name,
        cycle_order,
      }),
    });
    if (!createRes.ok) {
      const err = await createRes.json().catch(() => ({}));
      throw new Error(err.error || createRes.statusText);
    }
    const book = await createRes.json();
    bookId = book.id;
    if (batchCoverFile?.files?.length) {
      const form = new FormData();
      form.append('cover', batchCoverFile.files[0]);
      const coverRes = await fetch(`${API}/${bookId}/cover`, { method: 'POST', body: form });
      if (!coverRes.ok) {
        errors.push('Не удалось загрузить обложку');
      }
    }
    if (batchTextFiles?.files?.length) {
      const textList = Array.from(batchTextFiles.files);
      for (const tf of textList) {
        try {
          const form = new FormData();
          form.append('file', tf);
          const textRes = await fetch(`${API}/${bookId}/text`, { method: 'POST', body: form });
          if (!textRes.ok) errors.push(`${tf.name}: не удалось загрузить текст`);
        } catch (e) {
          errors.push(`${tf.name}: ${e.message || 'Ошибка загрузки текста'}`);
        }
      }
    }
    for (let i = 0; i < fileList.length; i++) {
      const file = fileList[i];
      try {
        const form = new FormData();
        form.append('file', file);
        const uploadRes = await fetch(`${API}/${bookId}/file`, { method: 'POST', body: form });
        if (!uploadRes.ok) errors.push(`${file.name}: не удалось загрузить`);
      } catch (e) {
        errors.push(`${file.name}: ${e.message || 'Ошибка'}`);
      }
      batchProgressText.textContent = `Файлов: ${i + 1} из ${fileList.length}`;
      batchProgressFill.style.width = `${(100 * (i + 1)) / fileList.length}%`;
    }
  } catch (e) {
    errors.push(e.message || 'Не удалось создать книгу');
  }
  btnBatchStart.disabled = false;
  if (errors.length) {
    batchErrors.innerHTML = errors.map(e => `<li>${escapeHtml(e)}</li>`).join('');
    toast(`Книга создана. Файлов с ошибкой: ${errors.length}`);
    await loadBooks();
  } else {
    batchProgress.style.display = 'none';
    batchTitle.value = '';
    if (batchNarrator) batchNarrator.value = '';
    if (batchCycleName) batchCycleName.value = '';
    if (batchCycleOrder) batchCycleOrder.value = '';
    if (batchDescription) batchDescription.value = '';
    if (batchCoverUrl) batchCoverUrl.value = '';
    if (batchCoverFile) batchCoverFile.value = '';
    batchCoverPreview?.hide();
    if (batchTextFiles) batchTextFiles.value = '';
    batchFiles.value = '';
    toast(`Книга «${title}»: загружено ${fileList.length} файл(ов)`);
    showPage('list');
    await loadBooks();
  }
});

document.addEventListener('click', (e) => {
  const a = e.target.closest('a[data-page]');
  if (!a || a.classList.contains('nav-link')) return;
  e.preventDefault();
  showPage(a.dataset.page);
  if (a.dataset.page === 'list') loadBooks().catch(() => {});
});

$('#btn-card-edit')?.addEventListener('click', () => {
  const id = $('#btn-card-edit').dataset.id;
  if (id) openEdit(id);
});

$('#btn-remove-file')?.addEventListener('click', () => {
  editRemoveFile = true;
  $('#edit-current-file').textContent = 'Файлы будут удалены при сохранении';
  $('#edit-current-file').style.display = '';
  $('#btn-remove-file').style.display = 'none';
  const fileInput = formEdit.querySelector('input[name="audio_file"]');
  if (fileInput) fileInput.value = '';
});

$('#btn-remove-cover')?.addEventListener('click', () => {
  editRemoveCover = true;
  $('#edit-current-cover').textContent = 'Загруженная обложка будет удалена при сохранении';
  $('#btn-remove-cover').style.display = 'none';
  const coverInput = formEdit.querySelector('input[name="cover_file"]');
  if (coverInput) coverInput.value = '';
  editCoverPreview?.sync();
});

// Player controls
if (playerPlayBtn && playerPrevBtn && playerNextBtn && playerProgressEl) {
  playerPlayBtn.addEventListener('click', () => {
    if (!playerAudio || !playerPlaylist.length) return;
    if (playerAudio.paused) {
      playerAudio.play().then(() => {
        playerPlayBtn.textContent = '⏸';
      }).catch(() => {});
    } else {
      playerAudio.pause();
      playerPlayBtn.textContent = '▶';
    }
  });

  playerPrevBtn.addEventListener('click', () => {
    if (!playerAudio || !playerPlaylist.length) return;
    playPrevTrack();
  });

  playerNextBtn.addEventListener('click', () => {
    if (!playerAudio || !playerPlaylist.length) return;
    playNextTrack();
  });

  playerProgressEl.addEventListener('input', () => {
    playerManualSeek = true;
  });

  playerProgressEl.addEventListener('change', () => {
    if (!playerAudio || !isFinite(playerAudio.duration)) {
      playerManualSeek = false;
      return;
    }
    const percent = Number(playerProgressEl.value) || 0;
    const target = (playerAudio.duration * percent) / 100;
    playerAudio.currentTime = target;
    playerManualSeek = false;
  });
}

if (searchInput) searchInput.addEventListener('input', filterAndRenderBooks);

showPage('list');
loadBooks();
