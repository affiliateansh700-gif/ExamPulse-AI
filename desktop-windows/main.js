'use strict';

const { app, BrowserWindow, ipcMain, dialog, shell, safeStorage } = require('electron');
const path = require('path');
const fs = require('fs');
const http = require('http');
const crypto = require('crypto');
const os = require('os');

const DEFAULT_CONFIG = {
  firebaseProjectId: 'gen-lang-client-0059492322',
  firebaseDatabaseId: 'ai-studio-android-exampuls-9a2117ba-602f-4527-8a67-a3c69678a8fc',
  firebaseMessagingSenderId: '840868381979',
  firebaseAuthDomain: 'gen-lang-client-0059492322.firebaseapp.com',
  firebaseWebApiKey: '',
  firebaseAppId: '',
  googleOAuthClientId: '',
  googleOAuthClientSecret: '',
  geminiApiKey: ''
};

let mainWindow = null;
let activeOAuthServer = null;

function getConfigPath() {
  return path.join(app.getPath('userData'), 'config.json');
}

function getSessionPath() {
  return path.join(app.getPath('userData'), 'session.bin');
}

function getDeviceIdPath() {
  return path.join(app.getPath('userData'), 'device-id.txt');
}

function loadEnvDefaults() {
  const envPath = path.join(__dirname, '.env');
  const out = {};
  if (fs.existsSync(envPath)) {
    try {
      const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed || trimmed.startsWith('#')) continue;
        const eq = trimmed.indexOf('=');
        if (eq <= 0) continue;
        const k = trimmed.slice(0, eq).trim();
        let v = trimmed.slice(eq + 1).trim();
        if ((v.startsWith('"') && v.endsWith('"')) || (v.startsWith("'") && v.endsWith("'"))) {
          v = v.slice(1, -1);
        }
        out[k] = v;
      }
    } catch (_) {
      // Ignore malformed .env file gracefully
    }
  }
  const readEnv = (key) => process.env[key] || out[key] || '';
  return {
    firebaseProjectId: readEnv('FIREBASE_PROJECT_ID') || DEFAULT_CONFIG.firebaseProjectId,
    firebaseDatabaseId: readEnv('FIREBASE_DATABASE_ID') || DEFAULT_CONFIG.firebaseDatabaseId,
    firebaseMessagingSenderId: readEnv('FIREBASE_MESSAGING_SENDER_ID') || DEFAULT_CONFIG.firebaseMessagingSenderId,
    firebaseAuthDomain: readEnv('FIREBASE_AUTH_DOMAIN') || DEFAULT_CONFIG.firebaseAuthDomain,
    firebaseWebApiKey: readEnv('FIREBASE_WEB_API_KEY'),
    firebaseAppId: readEnv('FIREBASE_APP_ID'),
    googleOAuthClientId: readEnv('GOOGLE_OAUTH_CLIENT_ID'),
    googleOAuthClientSecret: readEnv('GOOGLE_OAUTH_CLIENT_SECRET'),
    geminiApiKey: readEnv('GEMINI_API_KEY')
  };
}

function loadConfig() {
  const envDefaults = loadEnvDefaults();
  const cfgPath = getConfigPath();
  let saved = {};
  if (fs.existsSync(cfgPath)) {
    try {
      const parsed = JSON.parse(fs.readFileSync(cfgPath, 'utf8'));
      if (parsed && typeof parsed === 'object') saved = parsed;
    } catch (_) {
      saved = {};
    }
  }
  return {
    firebaseProjectId: String(saved.firebaseProjectId || envDefaults.firebaseProjectId || DEFAULT_CONFIG.firebaseProjectId).trim(),
    firebaseDatabaseId: String(saved.firebaseDatabaseId || envDefaults.firebaseDatabaseId || DEFAULT_CONFIG.firebaseDatabaseId).trim(),
    firebaseMessagingSenderId: String(saved.firebaseMessagingSenderId || envDefaults.firebaseMessagingSenderId || DEFAULT_CONFIG.firebaseMessagingSenderId).trim(),
    firebaseAuthDomain: String(saved.firebaseAuthDomain || envDefaults.firebaseAuthDomain || DEFAULT_CONFIG.firebaseAuthDomain).trim(),
    firebaseWebApiKey: String(saved.firebaseWebApiKey || envDefaults.firebaseWebApiKey || '').trim(),
    firebaseAppId: String(saved.firebaseAppId || envDefaults.firebaseAppId || '').trim(),
    googleOAuthClientId: String(saved.googleOAuthClientId || envDefaults.googleOAuthClientId || '').trim(),
    googleOAuthClientSecret: String(saved.googleOAuthClientSecret || envDefaults.googleOAuthClientSecret || '').trim(),
    geminiApiKey: String(saved.geminiApiKey || envDefaults.geminiApiKey || '').trim()
  };
}

function saveConfig(partial) {
  const current = loadConfig();
  const allowedKeys = Object.keys(DEFAULT_CONFIG);
  const next = { ...current };
  if (partial && typeof partial === 'object') {
    for (const key of allowedKeys) {
      if (Object.prototype.hasOwnProperty.call(partial, key)) {
        next[key] = String(partial[key] ?? '').trim();
      }
    }
  }
  if (!next.firebaseProjectId) next.firebaseProjectId = DEFAULT_CONFIG.firebaseProjectId;
  if (!next.firebaseDatabaseId) next.firebaseDatabaseId = DEFAULT_CONFIG.firebaseDatabaseId;
  const cfgPath = getConfigPath();
  fs.mkdirSync(path.dirname(cfgPath), { recursive: true });
  fs.writeFileSync(cfgPath, JSON.stringify(next, null, 2), { encoding: 'utf8', mode: 0o600 });
  return next;
}

function getOrCreateDeviceId() {
  const p = getDeviceIdPath();
  if (fs.existsSync(p)) {
    const existing = fs.readFileSync(p, 'utf8').trim();
    if (/^[a-zA-Z0-9_-]{8,64}$/.test(existing)) return existing;
  }
  const id = 'win_' + crypto.randomBytes(10).toString('hex');
  fs.mkdirSync(path.dirname(p), { recursive: true });
  fs.writeFileSync(p, id, { encoding: 'utf8', mode: 0o600 });
  return id;
}

function getDeviceInfo() {
  const hostname = os.hostname() || 'Windows PC';
  const rel = os.release() || '';
  return {
    deviceId: getOrCreateDeviceId(),
    deviceName: `Windows PC (${hostname}${rel ? ` • ${rel}` : ''})`.slice(0, 80)
  };
}

function saveEncryptedSession(sessionObj) {
  const p = getSessionPath();
  fs.mkdirSync(path.dirname(p), { recursive: true });
  if (!sessionObj) {
    if (fs.existsSync(p)) fs.unlinkSync(p);
    return true;
  }
  if (!safeStorage.isEncryptionAvailable()) {
    // Do not persist raw refresh tokens unencrypted on disk
    if (fs.existsSync(p)) fs.unlinkSync(p);
    return false;
  }
  const json = JSON.stringify(sessionObj);
  const encrypted = safeStorage.encryptString(json);
  fs.writeFileSync(p, encrypted, { mode: 0o600 });
  return true;
}

function loadEncryptedSession() {
  const p = getSessionPath();
  if (!fs.existsSync(p) || !safeStorage.isEncryptionAvailable()) return null;
  try {
    const buf = fs.readFileSync(p);
    const decrypted = safeStorage.decryptString(buf);
    const parsed = JSON.parse(decrypted);
    return parsed && typeof parsed === 'object' ? parsed : null;
  } catch (_) {
    return null;
  }
}

function isValidHttpsUrl(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || '').trim());
    return parsed.protocol === 'https:' && Boolean(parsed.hostname);
  } catch (_) {
    return false;
  }
}

function base64Url(buf) {
  return buf.toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function escapeHtml(text) {
  return String(text ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function closeActiveOAuthServer() {
  if (activeOAuthServer) {
    try { activeOAuthServer.close(); } catch (_) {}
    activeOAuthServer = null;
  }
}

async function runGoogleOAuthLoopback(clientId, clientSecret) {
  const trimmedClientId = String(clientId || '').trim();
  if (!trimmedClientId) {
    throw new Error('Google OAuth Client ID is required. Open Setup to add it.');
  }

  closeActiveOAuthServer();

  const codeVerifier = base64Url(crypto.randomBytes(32));
  const codeChallenge = base64Url(crypto.createHash('sha256').update(codeVerifier).digest());
  const state = base64Url(crypto.randomBytes(20));

  return new Promise((resolve, reject) => {
    let settled = false;
    const finish = (err, data) => {
      if (settled) return;
      settled = true;
      clearTimeout(timeoutId);
      closeActiveOAuthServer();
      if (err) reject(err);
      else resolve(data);
    };

    const server = http.createServer(async (req, res) => {
      try {
        const reqUrl = new URL(req.url || '/', 'http://127.0.0.1');
        if (reqUrl.pathname !== '/oauth/callback') {
          res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('Not found');
          return;
        }
        const errorParam = reqUrl.searchParams.get('error');
        const returnedState = reqUrl.searchParams.get('state');
        const code = reqUrl.searchParams.get('code');

        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        if (errorParam || !code || returnedState !== state) {
          res.end('<html><body style="background:#050A17;color:#F8FAFC;font-family:sans-serif;padding:40px;text-align:center;"><h2>Sign-in could not be completed</h2><p>You can close this browser tab and return to ExamPulse AI.</p></body></html>');
          finish(new Error(errorParam ? `Google sign-in denied: ${errorParam}` : 'OAuth state validation failed.'));
          return;
        }

        res.end('<html><body style="background:#050A17;color:#F8FAFC;font-family:sans-serif;padding:40px;text-align:center;"><h2 style="color:#00E5FF;">Signed in to ExamPulse AI</h2><p>You can close this tab and return to the desktop app.</p></body></html>');

        const port = server.address().port;
        const redirectUri = `http://127.0.0.1:${port}/oauth/callback`;
        const body = new URLSearchParams({
          code,
          client_id: trimmedClientId,
          redirect_uri: redirectUri,
          grant_type: 'authorization_code',
          code_verifier: codeVerifier
        });
        if (clientSecret && String(clientSecret).trim()) {
          body.set('client_secret', String(clientSecret).trim());
        }

        const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: body.toString()
        });
        const tokenJson = await tokenRes.json();
        if (!tokenRes.ok || !tokenJson.id_token) {
          finish(new Error(tokenJson.error_description || tokenJson.error || 'Token exchange failed.'));
          return;
        }
        finish(null, {
          idToken: tokenJson.id_token,
          accessToken: tokenJson.access_token || ''
        });
      } catch (err) {
        finish(err);
      }
    });

    activeOAuthServer = server;

    server.on('error', (err) => finish(err));

    server.listen(0, '127.0.0.1', async () => {
      try {
        const port = server.address().port;
        const redirectUri = `http://127.0.0.1:${port}/oauth/callback`;
        const authUrl = new URL('https://accounts.google.com/o/oauth2/v2/auth');
        authUrl.searchParams.set('client_id', trimmedClientId);
        authUrl.searchParams.set('redirect_uri', redirectUri);
        authUrl.searchParams.set('response_type', 'code');
        authUrl.searchParams.set('scope', 'openid email profile');
        authUrl.searchParams.set('state', state);
        authUrl.searchParams.set('code_challenge', codeChallenge);
        authUrl.searchParams.set('code_challenge_method', 'S256');
        authUrl.searchParams.set('prompt', 'select_account');
        await shell.openExternal(authUrl.toString());
      } catch (err) {
        finish(err);
      }
    });

    const timeoutId = setTimeout(() => {
      finish(new Error('Google Sign-In timed out after 3 minutes. Please try again.'));
    }, 180000);
  });
}

function buildReportPrintHtml(report) {
  const title = escapeHtml(report.title || 'ExamPulse Weakness Report');
  const subject = escapeHtml(report.subject || 'General');
  const accuracy = Number(report.accuracyPercent ?? 0).toFixed(1);
  const totalQ = Number(report.totalQuestions || 0);
  const correctQ = Number(report.correctCount || 0);
  const wrongQ = Number(report.wrongCount || 0);
  const skippedQ = Number(report.skippedCount || Math.max(0, totalQ - correctQ - wrongQ));
  const summary = escapeHtml(report.summaryInsight || '');

  const weakRows = (Array.isArray(report.weakTopics) ? report.weakTopics : [])
    .map((t) => `<li><strong>${escapeHtml(t.topic || t.name || t)}</strong>${t.reason ? ` — ${escapeHtml(t.reason)}` : ''}</li>`)
    .join('');

  const planRows = (Array.isArray(report.studyPlan) ? report.studyPlan : [])
    .map((s) => `<li><strong>${escapeHtml(s.title || s.topic || 'Step')}:</strong> ${escapeHtml(s.action || s.description || '')}</li>`)
    .join('');

  const qRows = (Array.isArray(report.questions) ? report.questions : [])
    .map((q) => {
      const status = String(q.markStatus || 'UNMARKED').toUpperCase();
      const color = status === 'CORRECT' ? '#15803d' : status === 'WRONG' ? '#b91c1c' : '#475569';
      return `<tr>
        <td>${escapeHtml(q.questionNumber ?? '')}</td>
        <td><strong>${escapeHtml(q.topic || 'General')}</strong><br/><span style="color:#475569;">${escapeHtml(q.questionSummary || '')}</span></td>
        <td>${escapeHtml(q.officialAnswer || '-')}</td>
        <td style="color:${color};font-weight:700;">${escapeHtml(status)}</td>
      </tr>`;
    })
    .join('');

  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<style>
  @page { size: A4; margin: 14mm; }
  body { font-family: 'Segoe UI', Arial, sans-serif; color: #0f172a; line-height: 1.45; font-size: 11px; }
  .header { border-bottom: 3px solid #0284c7; padding-bottom: 10px; margin-bottom: 14px; display: flex; justify-content: space-between; align-items: baseline; }
  h1 { font-size: 19px; margin: 0; color: #0f172a; }
  .brand { font-size: 11px; color: #0284c7; font-weight: 700; letter-spacing: 0.4px; }
  .stats { display: flex; gap: 10px; margin-bottom: 14px; }
  .stat { flex: 1; border: 1px solid #cbd5e1; border-radius: 8px; padding: 8px 10px; background: #f8fafc; }
  .stat-label { font-size: 10px; color: #64748b; text-transform: uppercase; }
  .stat-value { font-size: 16px; font-weight: 700; margin-top: 2px; }
  h2 { font-size: 13px; color: #0f172a; border-left: 3px solid #6366f1; padding-left: 8px; margin: 14px 0 6px; }
  ul { margin: 4px 0 0 18px; padding: 0; }
  li { margin-bottom: 4px; }
  table { width: 100%; border-collapse: collapse; margin-top: 8px; font-size: 10px; }
  th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; vertical-align: top; }
  th { background: #e2e8f0; font-weight: 700; }
  .footer { margin-top: 18px; font-size: 9px; color: #64748b; text-align: center; border-top: 1px solid #e2e8f0; padding-top: 6px; }
</style>
</head>
<body>
  <div class="header">
    <div>
      <h1>${title}</h1>
      <div style="color:#475569;margin-top:2px;">Subject: ${subject}</div>
    </div>
    <div class="brand">ExamPulse AI • AnshSoni Developer</div>
  </div>
  <div class="stats">
    <div class="stat"><div class="stat-label">Accuracy</div><div class="stat-value" style="color:#0284c7;">${accuracy}%</div></div>
    <div class="stat"><div class="stat-label">Total</div><div class="stat-value">${totalQ}</div></div>
    <div class="stat"><div class="stat-label">Correct</div><div class="stat-value" style="color:#15803d;">${correctQ}</div></div>
    <div class="stat"><div class="stat-label">Wrong</div><div class="stat-value" style="color:#b91c1c;">${wrongQ}</div></div>
    <div class="stat"><div class="stat-label">Skipped</div><div class="stat-value" style="color:#475569;">${skippedQ}</div></div>
  </div>
  ${summary ? `<h2>Summary Insight</h2><p>${summary}</p>` : ''}
  ${weakRows ? `<h2>Weak Topics</h2><ul>${weakRows}</ul>` : ''}
  ${planRows ? `<h2>Actionable Study Plan</h2><ul>${planRows}</ul>` : ''}
  ${qRows ? `<h2>Question Breakdown</h2><table><thead><tr><th style="width:42px;">#</th><th>Question / Topic</th><th style="width:72px;">Answer</th><th style="width:78px;">Status</th></tr></thead><tbody>${qRows}</tbody></table>` : ''}
  <div class="footer">Generated by ExamPulse AI Desktop for Windows • Crisp A4 Print Export</div>
</body>
</html>`;
}

async function exportReportPdf(report, mode = 'save') {
  const safeBase = String(report.title || 'ExamPulse-Report')
    .replace(/[^a-zA-Z0-9_-]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 60) || 'ExamPulse-Report';

  const printWin = new BrowserWindow({
    show: false,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });

  try {
    const html = buildReportPrintHtml(report);
    await printWin.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(html));

    if (mode === 'print') {
      await new Promise((resolve, reject) => {
        printWin.webContents.print({ silent: false, printBackground: true }, (success, failureReason) => {
          if (!success && failureReason && failureReason !== 'cancelled') {
            reject(new Error(failureReason));
          } else {
            resolve();
          }
        });
      });
      return { ok: true, printed: true };
    }

    const pdfBuffer = await printWin.webContents.printToPDF({
      pageSize: 'A4',
      printBackground: true,
      preferCSSPageSize: true
    });

    const saveRes = await dialog.showSaveDialog(mainWindow, {
      title: 'Save Weakness Report PDF',
      defaultPath: path.join(app.getPath('documents'), `${safeBase}.pdf`),
      filters: [{ name: 'PDF Documents', extensions: ['pdf'] }]
    });

    if (saveRes.canceled || !saveRes.filePath) {
      return { ok: false, canceled: true };
    }

    fs.writeFileSync(saveRes.filePath, pdfBuffer);
    return { ok: true, filePath: saveRes.filePath };
  } finally {
    if (!printWin.isDestroyed()) printWin.close();
  }
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1200,
    height: 800,
    minWidth: 900,
    minHeight: 640,
    backgroundColor: '#050A17',
    title: 'ExamPulse AI',
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (isValidHttpsUrl(url)) {
      shell.openExternal(url);
    }
    return { action: 'deny' };
  });

  mainWindow.webContents.on('will-navigate', (event, targetUrl) => {
    if (!targetUrl.startsWith('file://')) {
      event.preventDefault();
      if (isValidHttpsUrl(targetUrl)) shell.openExternal(targetUrl);
    }
  });

  mainWindow.loadFile(path.join(__dirname, 'renderer', 'index.html'));
}

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  app.whenReady().then(() => {
    ipcMain.handle('app:get-meta', () => ({
      version: app.getVersion(),
      platform: process.platform,
      ...getDeviceInfo()
    }));

    ipcMain.handle('config:get', () => loadConfig());
    ipcMain.handle('config:save', (_event, partial) => saveConfig(partial));

    ipcMain.handle('session:load', () => loadEncryptedSession());
    ipcMain.handle('session:save', (_event, sessionObj) => saveEncryptedSession(sessionObj));

    ipcMain.handle('auth:google-oauth', async () => {
      const cfg = loadConfig();
      return runGoogleOAuthLoopback(cfg.googleOAuthClientId, cfg.googleOAuthClientSecret);
    });

    ipcMain.handle('pdf:export', async (_event, payload) => {
      const report = payload && payload.report ? payload.report : {};
      const mode = payload && payload.mode === 'print' ? 'print' : 'save';
      return exportReportPdf(report, mode);
    });

    ipcMain.handle('dialog:pick-pdfs', async () => {
      const res = await dialog.showOpenDialog(mainWindow, {
        title: 'Select PDF File',
        properties: ['openFile'],
        filters: [{ name: 'PDF Files', extensions: ['pdf'] }]
      });
      if (res.canceled || !res.filePaths || res.filePaths.length === 0) return null;
      const filePath = res.filePaths[0];
      const stat = fs.statSync(filePath);
      if (stat.size > 20 * 1024 * 1024) {
        throw new Error('Selected PDF is larger than 20 MB.');
      }
      const dataBase64 = fs.readFileSync(filePath).toString('base64');
      return {
        name: path.basename(filePath),
        sizeBytes: stat.size,
        dataBase64
      };
    });

    ipcMain.handle('shell:open-https', async (_event, rawUrl) => {
      if (!isValidHttpsUrl(rawUrl)) {
        throw new Error('Only valid https:// URLs can be opened externally.');
      }
      await shell.openExternal(String(rawUrl).trim());
      return true;
    });

    createWindow();

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) createWindow();
    });
  });

  app.on('window-all-closed', () => {
    closeActiveOAuthServer();
    if (process.platform !== 'darwin') app.quit();
  });
}
