const $ = (sel, el = document) => el.querySelector(sel);

const loginPanel = $('#login-panel');
const adminPanel = $('#admin-panel');
const loginForm = $('#login-form');
const loginError = $('#login-error');
const configWarning = $('#admin-config-warning');
const adminResult = $('#admin-result');
const btnLogout = $('#btn-logout');

function showLogin() {
  if (loginPanel) loginPanel.style.display = '';
  if (adminPanel) adminPanel.style.display = 'none';
}

function showAdmin() {
  if (loginPanel) loginPanel.style.display = 'none';
  if (adminPanel) adminPanel.style.display = '';
  if (adminResult) {
    adminResult.textContent = '';
    adminResult.classList.remove('success');
  }
}

async function refreshSession() {
  try {
    const res = await fetch('/api/admin/me', { credentials: 'same-origin' });
    const data = await res.json().catch(() => ({}));
    if (configWarning) {
      configWarning.style.display = data.passwordConfigured === false ? 'block' : 'none';
    }
    if (data.ok) {
      showAdmin();
    } else {
      showLogin();
    }
  } catch {
    showLogin();
  }
}

loginForm?.addEventListener('submit', async (e) => {
  e.preventDefault();
  const input = $('#admin-password');
  const password = input?.value || '';
  if (loginError) {
    loginError.style.display = 'none';
    loginError.textContent = '';
  }
  try {
    const res = await fetch('/api/admin/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      if (loginError) {
        loginError.textContent = data.error || res.statusText || 'Ошибка входа';
        loginError.style.display = '';
      }
      return;
    }
    if (input) input.value = '';
    showAdmin();
  } catch (err) {
    if (loginError) {
      loginError.textContent = err.message || 'Сеть недоступна';
      loginError.style.display = '';
    }
  }
});

btnLogout?.addEventListener('click', async () => {
  try {
    await fetch('/api/admin/logout', { method: 'POST', credentials: 'same-origin' });
  } catch (_) {}
  showLogin();
});

function setResult(msg, ok) {
  if (!adminResult) return;
  adminResult.textContent = msg;
  adminResult.classList.toggle('success', !!ok);
}

$('#btn-purge-empty-files')?.addEventListener('click', async () => {
  if (!confirm('Удалить из каталога записи об аудио и текстовых файлах, которых нет на диске или они пустые (0 байт)? Битые загруженные обложки будут сброшены.')) return;
  setResult('Выполняется…', false);
  try {
    const res = await fetch('/api/maintenance/purge-empty-files', { method: 'POST', credentials: 'same-origin' });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || res.statusText);
    setResult(data.message || JSON.stringify(data, null, 2), true);
  } catch (e) {
    setResult(e.message || 'Ошибка', false);
  }
});

$('#btn-delete-empty-books')?.addEventListener('click', async () => {
  if (!confirm('Удалить все книги, у которых нет аудиофайлов и нет текстовых версий? Записи и обложки этих книг будут удалены безвозвратно.')) return;
  setResult('Выполняется…', false);
  try {
    const res = await fetch('/api/maintenance/delete-empty-books', { method: 'POST', credentials: 'same-origin' });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || res.statusText);
    setResult(data.message || JSON.stringify(data, null, 2), true);
  } catch (e) {
    setResult(e.message || 'Ошибка', false);
  }
});

refreshSession();
