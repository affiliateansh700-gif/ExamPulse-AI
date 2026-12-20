'use strict';

(function (global) {
  function toFirestoreValue(val) {
    if (val === null || val === undefined) return { nullValue: null };
    if (typeof val === 'boolean') return { booleanValue: val };
    if (typeof val === 'number') {
      if (Number.isInteger(val)) return { integerValue: String(val) };
      return { doubleValue: val };
    }
    if (typeof val === 'string') return { stringValue: val };
    if (Array.isArray(val)) {
      return { arrayValue: { values: val.map((item) => toFirestoreValue(item)) } };
    }
    if (typeof val === 'object') {
      const fields = {};
      for (const [k, v] of Object.entries(val)) {
        if (v !== undefined) fields[k] = toFirestoreValue(v);
      }
      return { mapValue: { fields } };
    }
    return { stringValue: String(val) };
  }

  function fromFirestoreValue(raw) {
    if (!raw || typeof raw !== 'object') return null;
    if ('stringValue' in raw) return raw.stringValue;
    if ('integerValue' in raw) return Number(raw.integerValue);
    if ('doubleValue' in raw) return Number(raw.doubleValue);
    if ('booleanValue' in raw) return Boolean(raw.booleanValue);
    if ('nullValue' in raw) return null;
    if ('timestampValue' in raw) return raw.timestampValue;
    if ('arrayValue' in raw) {
      const vals = raw.arrayValue && Array.isArray(raw.arrayValue.values) ? raw.arrayValue.values : [];
      return vals.map((item) => fromFirestoreValue(item));
    }
    if ('mapValue' in raw) {
      const out = {};
      const fields = raw.mapValue && raw.mapValue.fields ? raw.mapValue.fields : {};
      for (const [k, v] of Object.entries(fields)) {
        out[k] = fromFirestoreValue(v);
      }
      return out;
    }
    return null;
  }

  function docToObject(doc) {
    const out = {};
    if (doc && doc.name) {
      const parts = doc.name.split('/');
      out._id = parts[parts.length - 1];
    }
    const fields = doc && doc.fields ? doc.fields : {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = fromFirestoreValue(v);
    }
    return out;
  }

  function toFirestoreFields(obj) {
    const fields = {};
    for (const [k, v] of Object.entries(obj)) {
      if (v !== undefined) fields[k] = toFirestoreValue(v);
    }
    return { fields };
  }

  function resolveDirectDownloadUrl(rawUrl) {
    const trimmed = String(rawUrl || '').trim();
    try {
      const parsed = new URL(trimmed);
      if (parsed.protocol !== 'https:') return '';
      const host = parsed.hostname.toLowerCase();
      if (host === 'drive.google.com' || host === 'docs.google.com') {
        const match = trimmed.match(/\/file\/d\/([a-zA-Z0-9_-]{10,})/) || trimmed.match(/[?&]id=([a-zA-Z0-9_-]{10,})/);
        if (match && match[1]) {
          return `https://drive.usercontent.google.com/download?id=${match[1]}&export=download&confirm=t`;
        }
      }
      if (host === 'www.dropbox.com' || host === 'dropbox.com') {
        parsed.searchParams.set('dl', '1');
        return parsed.toString();
      }
      return trimmed;
    } catch (_) {
      return '';
    }
  }

  class FirebaseDesktopClient {
    constructor() {
      this.config = null;
      this.session = null;
      this.deviceId = '';
      this.deviceName = 'Windows PC';
    }

    configure(config, meta) {
      this.config = config || {};
      if (meta) {
        this.deviceId = meta.deviceId || this.deviceId;
        this.deviceName = meta.deviceName || this.deviceName;
      }
    }

    hasFirebaseConfig() {
      return Boolean(
        this.config &&
        this.config.firebaseProjectId &&
        this.config.firebaseDatabaseId &&
        this.config.firebaseWebApiKey
      );
    }

    get docsBaseUrl() {
      const p = encodeURIComponent(this.config.firebaseProjectId);
      const d = encodeURIComponent(this.config.firebaseDatabaseId);
      return `https://firestore.googleapis.com/v1/projects/${p}/databases/${d}/documents`;
    }

    async signInWithGoogleTokens(idToken, accessToken) {
      if (!this.config.firebaseWebApiKey) {
        throw new Error('Firebase Web API Key is missing. Open Setup first.');
      }
      const url = `https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${encodeURIComponent(this.config.firebaseWebApiKey)}`;
      const postParts = [`id_token=${encodeURIComponent(idToken)}`, 'providerId=google.com'];
      if (accessToken) postParts.push(`access_token=${encodeURIComponent(accessToken)}`);

      const res = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          postBody: postParts.join('&'),
          requestUri: 'http://127.0.0.1',
          returnIdpCredential: true,
          returnSecureToken: true
        })
      });
      const json = await res.json();
      if (!res.ok) {
        throw new Error((json.error && json.error.message) || 'Firebase Google sign-in failed.');
      }
      this.session = {
        uid: json.localId,
        email: json.email || '',
        displayName: json.displayName || json.email || 'Student',
        idToken: json.idToken,
        refreshToken: json.refreshToken,
        expiresAt: Date.now() + (Number(json.expiresIn || 3600) - 60) * 1000
      };
      return this.session;
    }

    async restoreSession(savedSession) {
      if (!savedSession || !savedSession.refreshToken || !this.config.firebaseWebApiKey) return null;
      this.session = savedSession;
      await this.ensureFreshToken();
      return this.session;
    }

    async ensureFreshToken() {
      if (!this.session) throw new Error('Not signed in.');
      if (this.session.idToken && Date.now() < Number(this.session.expiresAt || 0)) {
        return this.session.idToken;
      }
      if (!this.session.refreshToken) throw new Error('Session expired. Please sign in again.');
      const url = `https://securetoken.googleapis.com/v1/token?key=${encodeURIComponent(this.config.firebaseWebApiKey)}`;
      const res = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
          grant_type: 'refresh_token',
          refresh_token: this.session.refreshToken
        }).toString()
      });
      const json = await res.json();
      if (!res.ok || !json.id_token) {
        this.session = null;
        throw new Error('Your session expired. Please sign in with Google again.');
      }
      this.session.idToken = json.id_token;
      this.session.refreshToken = json.refresh_token || this.session.refreshToken;
      this.session.expiresAt = Date.now() + (Number(json.expires_in || 3600) - 60) * 1000;
      if (global.examPulseAPI) {
        await global.examPulseAPI.saveSession(this.session);
      }
      return this.session.idToken;
    }

    async firestoreRequest(method, relativePath, bodyObj) {
      const token = await this.ensureFreshToken();
      const url = `${this.docsBaseUrl}/${relativePath}`;
      const res = await fetch(url, {
        method,
        headers: {
          Authorization: `Bearer ${token}`,
          'Content-Type': 'application/json'
        },
        body: bodyObj ? JSON.stringify(bodyObj) : undefined
      });
      if (res.status === 404) return null;
      const text = await res.text();
      const json = text ? JSON.parse(text) : null;
      if (!res.ok) {
        const msg = (json && json.error && json.error.message) || `Firestore error ${res.status}`;
        throw new Error(msg);
      }
      return json;
    }

    async registerUserAndSession() {
      const uid = this.session.uid;
      const nowIso = new Date().toISOString();
      await this.firestoreRequest('PATCH', `users/${encodeURIComponent(uid)}`, toFirestoreFields({
        userId: uid,
        email: this.session.email,
        displayName: this.session.displayName,
        lastActiveAt: nowIso,
        updatedAt: nowIso
      }));
      const sessionToken = 'tok_' + Math.random().toString(36).slice(2) + Date.now().toString(36);
      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/sessions/${encodeURIComponent(this.deviceId)}`,
        toFirestoreFields({
          userId: uid,
          deviceId: this.deviceId,
          deviceName: this.deviceName,
          sessionToken,
          active: true,
          kickedByDeviceId: '',
          kickedByDeviceName: '',
          lastSeenAt: nowIso,
          updatedAt: nowIso
        })
      );
    }

    async listSessions() {
      const uid = this.session.uid;
      const json = await this.firestoreRequest('GET', `users/${encodeURIComponent(uid)}/sessions?pageSize=100`);
      const docs = json && Array.isArray(json.documents) ? json.documents : [];
      return docs.map(docToObject);
    }

    async signOutDevice(targetDeviceId) {
      const uid = this.session.uid;
      const nowIso = new Date().toISOString();
      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/sessions/${encodeURIComponent(targetDeviceId)}?updateMask.fieldPaths=active&updateMask.fieldPaths=kickedByDeviceId&updateMask.fieldPaths=kickedByDeviceName&updateMask.fieldPaths=updatedAt`,
        toFirestoreFields({
          active: false,
          kickedByDeviceId: this.deviceId,
          kickedByDeviceName: this.deviceName,
          updatedAt: nowIso
        })
      );
    }

    async fetchPreferences() {
      const uid = this.session.uid;
      const doc = await this.firestoreRequest('GET', `users/${encodeURIComponent(uid)}/settings/preferences`);
      return doc ? docToObject(doc) : { showScoreGraph: false };
    }

    async saveShowScoreGraph(enabled) {
      const uid = this.session.uid;
      const nowIso = new Date().toISOString();
      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/settings/preferences?updateMask.fieldPaths=userId&updateMask.fieldPaths=showScoreGraph&updateMask.fieldPaths=updatedAt`,
        toFirestoreFields({
          userId: uid,
          showScoreGraph: Boolean(enabled),
          updatedAt: nowIso
        })
      );
    }

    async fetchReports() {
      const uid = this.session.uid;
      const json = await this.firestoreRequest('GET', `users/${encodeURIComponent(uid)}/reports?pageSize=100`);
      const docs = json && Array.isArray(json.documents) ? json.documents : [];
      return docs
        .map(docToObject)
        .sort((a, b) => Number(b.testDateMillis || b.clientCreatedAtMillis || 0) - Number(a.testDateMillis || a.clientCreatedAtMillis || 0));
    }

    async fetchReportQuestions(reportId) {
      const uid = this.session.uid;
      const json = await this.firestoreRequest(
        'GET',
        `users/${encodeURIComponent(uid)}/reports/${encodeURIComponent(reportId)}/questions?pageSize=300`
      );
      const docs = json && Array.isArray(json.documents) ? json.documents : [];
      return docs
        .map(docToObject)
        .sort((a, b) => Number(a.questionNumber || 0) - Number(b.questionNumber || 0));
    }

    async updateQuestionMark(report, question, nextStatus) {
      const uid = this.session.uid;
      const nowIso = new Date().toISOString();
      const qId = question._id;
      const reportId = report._id;

      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/reports/${encodeURIComponent(reportId)}/questions/${encodeURIComponent(qId)}?updateMask.fieldPaths=markStatus&updateMask.fieldPaths=updatedAt`,
        toFirestoreFields({ markStatus: nextStatus, updatedAt: nowIso })
      );

      question.markStatus = nextStatus;
      const allQs = await this.fetchReportQuestions(reportId);
      const total = allQs.length;
      let correct = 0;
      let wrong = 0;
      for (const item of allQs) {
        if (item.markStatus === 'CORRECT') correct += 1;
        else if (item.markStatus === 'WRONG') wrong += 1;
      }
      const skipped = Math.max(0, total - correct - wrong);
      const accuracy = total > 0 ? Math.round((correct / total) * 1000) / 10 : 0;

      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/reports/${encodeURIComponent(reportId)}?updateMask.fieldPaths=totalQuestions&updateMask.fieldPaths=correctCount&updateMask.fieldPaths=wrongCount&updateMask.fieldPaths=skippedCount&updateMask.fieldPaths=accuracyPercent&updateMask.fieldPaths=updatedAt`,
        toFirestoreFields({
          totalQuestions: total,
          correctCount: correct,
          wrongCount: wrong,
          skippedCount: skipped,
          accuracyPercent: accuracy,
          updatedAt: nowIso
        })
      );

      return { questions: allQs, total, correct, wrong, skipped, accuracy };
    }

    async createReport(payload) {
      const uid = this.session.uid;
      const nowMs = Date.now();
      const nowIso = new Date(nowMs).toISOString();
      const reportId = `win_rep_${nowMs}`;
      const qs = Array.isArray(payload.questions) ? payload.questions : [];
      const correct = qs.filter((q) => q.markStatus === 'CORRECT').length;
      const wrong = qs.filter((q) => q.markStatus === 'WRONG').length;
      const total = qs.length;
      const skipped = Math.max(0, total - correct - wrong);
      const accuracy = total > 0 ? Math.round((correct / total) * 1000) / 10 : 0;

      const reportData = {
        userId: uid,
        title: String(payload.title || 'Desktop Test Analysis').slice(0, 120),
        subject: String(payload.subject || 'General').slice(0, 60),
        questionPaperName: String(payload.questionPaperName || ''),
        answerKeyName: String(payload.answerKeyName || ''),
        totalQuestions: total,
        correctCount: correct,
        wrongCount: wrong,
        skippedCount: skipped,
        accuracyPercent: accuracy,
        summaryInsight: String(payload.summaryInsight || ''),
        weakTopics: Array.isArray(payload.weakTopics) ? payload.weakTopics : [],
        studyPlan: Array.isArray(payload.studyPlan) ? payload.studyPlan : [],
        aiEngineUsed: String(payload.aiEngineUsed || 'Windows Desktop'),
        testDateMillis: nowMs,
        clientCreatedAtMillis: nowMs,
        createdAt: nowIso,
        updatedAt: nowIso
      };

      await this.firestoreRequest('PATCH', `users/${encodeURIComponent(uid)}/reports/${encodeURIComponent(reportId)}`, toFirestoreFields(reportData));

      for (let i = 0; i < qs.length; i += 1) {
        const q = qs[i];
        const qId = `q_${i + 1}`;
        await this.firestoreRequest(
          'PATCH',
          `users/${encodeURIComponent(uid)}/reports/${encodeURIComponent(reportId)}/questions/${qId}`,
          toFirestoreFields({
            userId: uid,
            reportId,
            questionNumber: Number(q.questionNumber || i + 1),
            questionSummary: String(q.questionSummary || ''),
            topic: String(q.topic || 'General'),
            difficulty: String(q.difficulty || 'Medium'),
            officialAnswer: String(q.officialAnswer || ''),
            markStatus: String(q.markStatus || 'UNMARKED'),
            explanation: String(q.explanation || ''),
            createdAt: nowIso,
            updatedAt: nowIso
          })
        );
      }

      return { _id: reportId, ...reportData };
    }

    async fetchChapterReviews() {
      const uid = this.session.uid;
      const json = await this.firestoreRequest('GET', `users/${encodeURIComponent(uid)}/chapter_reviews?pageSize=200`);
      const docs = json && Array.isArray(json.documents) ? json.documents : [];
      return docs.map(docToObject);
    }

    async saveChapterReview(chapter) {
      const uid = this.session.uid;
      const nowMs = Date.now();
      const nowIso = new Date(nowMs).toISOString();
      const chapterId = String(chapter.chapterId || chapter._id || `ch_${nowMs}`).replace(/[^a-zA-Z0-9_-]/g, '_');
      const data = {
        userId: uid,
        chapterId,
        chapterName: String(chapter.chapterName || '').trim(),
        classLevel: String(chapter.classLevel || '12th').trim(),
        subject: String(chapter.subject || 'Physics').trim(),
        weakTopics: String(chapter.weakTopics || ''),
        reviseTopics: String(chapter.reviseTopics || ''),
        practiceQuestionsCount: Number(chapter.practiceQuestionsCount || 0),
        clientUpdatedAt: nowMs,
        updatedAt: nowIso
      };
      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/chapter_reviews/${encodeURIComponent(chapterId)}`,
        toFirestoreFields(data)
      );
      return { _id: chapterId, ...data };
    }

    async fetchChats() {
      const uid = this.session.uid;
      const json = await this.firestoreRequest('GET', `users/${encodeURIComponent(uid)}/chats?pageSize=200`);
      const docs = json && Array.isArray(json.documents) ? json.documents : [];
      return docs
        .map(docToObject)
        .sort((a, b) => Number(a.clientTimestamp || 0) - Number(b.clientTimestamp || 0));
    }

    async saveChatMessage(role, content, engineUsed) {
      const uid = this.session.uid;
      const nowMs = Date.now();
      const nowIso = new Date(nowMs).toISOString();
      const msgId = `msg_${nowMs}_${Math.random().toString(36).slice(2, 7)}`;
      const data = {
        userId: uid,
        reportCloudId: '',
        role,
        content: String(content || ''),
        engineUsed: String(engineUsed || 'Windows Desktop'),
        clientTimestamp: nowMs,
        createdAt: nowIso,
        updatedAt: nowIso
      };
      await this.firestoreRequest(
        'PATCH',
        `users/${encodeURIComponent(uid)}/chats/${encodeURIComponent(msgId)}`,
        toFirestoreFields(data)
      );
      return { _id: msgId, ...data };
    }

    async checkLatestRelease() {
      const doc = await this.firestoreRequest('GET', 'app_config/latest_release');
      if (!doc) return null;
      const data = docToObject(doc);
      const rawWinUrl = data.windowsExeUrl || data.windows_exe_url || data.exeUrl || data.exe_url || data.desktopUrl || data.windowsUrl || '';
      const rawApkUrl = data.apkUrl || data.apk_url || '';
      return {
        latestVersionCode: Number(data.latestVersionCode || data.latest_version_code || 0),
        latestVersionName: String(data.latestVersionName || data.latest_version_name || ''),
        releaseNotes: String(data.releaseNotes || data.release_notes || ''),
        apkUrl: resolveDirectDownloadUrl(rawApkUrl),
        windowsExeUrl: resolveDirectDownloadUrl(rawWinUrl),
        windowsVersionName: String(data.windowsVersionName || data.windows_version_name || data.latestVersionName || ''),
        windowsNotes: String(data.windowsNotes || data.windows_notes || data.releaseNotes || '')
      };
    }

    async askGemini(promptText, pdfParts) {
      const key = String((this.config && this.config.geminiApiKey) || '').trim();
      if (!key) {
        throw new Error('Add your Gemini API key in Setup to run AI analysis or Ask AI directly on Windows.');
      }
      const parts = [{ text: promptText }];
      if (Array.isArray(pdfParts)) {
        for (const p of pdfParts) {
          if (p && p.dataBase64) {
            parts.push({
              inlineData: {
                mimeType: 'application/pdf',
                data: p.dataBase64
              }
            });
          }
        }
      }
      const url = `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(key)}`;
      const res = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ contents: [{ role: 'user', parts }] })
      });
      const json = await res.json();
      if (!res.ok) {
        throw new Error((json.error && json.error.message) || `Gemini error ${res.status}`);
      }
      const cand = json.candidates && json.candidates[0];
      const textParts = cand && cand.content && Array.isArray(cand.content.parts)
        ? cand.content.parts.map((x) => x.text || '').join('\n')
        : '';
      return textParts.trim() || 'No response received.';
    }
  }

  global.FirebaseDesktopClient = FirebaseDesktopClient;
  global.resolveDirectDownloadUrl = resolveDirectDownloadUrl;
})(window);
