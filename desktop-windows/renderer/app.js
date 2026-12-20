'use strict';

(function () {
  const api = window.examPulseAPI;
  const db = new window.FirebaseDesktopClient();

  const state = {
    meta: { version: '1.0.0', deviceId: 'win_local', deviceName: 'Windows PC' },
    config: null,
    user: null,
    tab: 'analyze',
    loading: true,
    syncing: false,
    lastSyncedAt: 0,
    banner: null,
    showScoreGraph: false,
    sessions: [],
    reports: [],
    selectedReport: null,
    selectedQuestions: [],
    chapters: [],
    chats: [],
    qpPdf: null,
    akPdf: null,
    analyzeTitle: '',
    analyzeSubject: 'Physics',
    analyzing: false,
    chatInput: '',
    chatSending: false,
    modal: null, // 'account' | 'updates' | 'setup' | null
    releaseInfo: null,
    releaseLoading: false,
    releaseError: ''
  };

  function el(tag, attrs, children) {
    const node = document.createElement(tag);
    if (attrs) {
      for (const [k, v] of Object.entries(attrs)) {
        if (v === undefined || v === null || v === false) continue;
        if (k === 'className') node.className = v;
        else if (k.startsWith('on') && typeof v === 'function') {
          node.addEventListener(k.slice(2).toLowerCase(), v);
        } else if (k === 'value') {
          node.value = v;
        } else {
          node.setAttribute(k, v === true ? '' : String(v));
        }
      }
    }
    if (Array.isArray(children)) {
      for (const child of children) {
        if (child === null || child === undefined || child === false) continue;
        if (typeof child === 'string' || typeof child === 'number') {
          node.appendChild(document.createTextNode(String(child)));
        } else {
          node.appendChild(child);
        }
      }
    }
    return node;
  }

  function setBanner(type, text) {
    state.banner = text ? { type, text } : null;
    render();
  }

  function formatTime(ms) {
    if (!ms) return 'Not synced yet';
    return new Date(ms).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  }

  async function init() {
    try {
      state.meta = await api.getMeta();
      state.config = await api.getConfig();
      db.configure(state.config, state.meta);

      if (db.hasFirebaseConfig()) {
        const saved = await api.loadSession();
        if (saved) {
          try {
            const restored = await db.restoreSession(saved);
            if (restored) {
              state.user = restored;
              await db.registerUserAndSession();
              await syncAllData(true);
            }
          } catch (_) {
            await api.saveSession(null);
          }
        }
      }
    } catch (err) {
      setBanner('error', err.message || 'Initialization failed.');
    } finally {
      state.loading = false;
      render();
    }
  }

  async function syncAllData(silent) {
    if (!state.user || state.syncing) return;
    state.syncing = true;
    if (!silent) render();
    try {
      const [prefs, sessions, reports, chapters, chats] = await Promise.all([
        db.fetchPreferences(),
        db.listSessions(),
        db.fetchReports(),
        db.fetchChapterReviews(),
        db.fetchChats()
      ]);
      const mine = sessions.find((s) => (s._id || s.deviceId) === state.meta.deviceId);
      if (mine && mine.active === false) {
        await signOutLocal('This Windows device was signed out remotely from another device.');
        return;
      }
      state.showScoreGraph = Boolean(prefs && prefs.showScoreGraph);
      state.sessions = sessions.filter((s) => s.active !== false);
      state.reports = reports;
      state.chapters = chapters;
      state.chats = chats;
      state.lastSyncedAt = Date.now();
      if (state.selectedReport) {
        const updated = reports.find((r) => r._id === state.selectedReport._id);
        if (updated) {
          state.selectedReport = updated;
          state.selectedQuestions = await db.fetchReportQuestions(updated._id);
        }
      }
      if (!silent) setBanner('success', 'Cloud sync completed.');
    } catch (err) {
      setBanner('error', err.message || 'Sync failed.');
    } finally {
      state.syncing = false;
      render();
    }
  }

  async function handleGoogleSignIn() {
    if (!db.hasFirebaseConfig()) {
      state.modal = 'setup';
      render();
      return;
    }
    try {
      setBanner('info', 'Opening your browser for Google Sign-In…');
      const oauth = await api.startGoogleOAuth();
      const session = await db.signInWithGoogleTokens(oauth.idToken, oauth.accessToken);
      state.user = session;
      await api.saveSession(session);
      await db.registerUserAndSession();
      state.banner = null;
      await syncAllData(true);
    } catch (err) {
      setBanner('error', err.message || 'Google Sign-In failed.');
    }
  }

  async function signOutLocal(notice) {
    try {
      if (state.user) {
        await db.signOutDevice(state.meta.deviceId).catch(() => {});
      }
    } finally {
      await api.saveSession(null);
      db.session = null;
      state.user = null;
      state.sessions = [];
      state.reports = [];
      state.selectedReport = null;
      state.selectedQuestions = [];
      state.chapters = [];
      state.chats = [];
      state.modal = null;
      state.banner = notice ? { type: 'info', text: notice } : null;
      render();
    }
  }

  async function openReport(report) {
    state.selectedReport = report;
    state.selectedQuestions = [];
    render();
    try {
      state.selectedQuestions = await db.fetchReportQuestions(report._id);
    } catch (err) {
      setBanner('error', err.message || 'Failed to load questions.');
    }
    render();
  }

  async function markQuestion(q, nextStatus) {
    if (!state.selectedReport) return;
    try {
      const result = await db.updateQuestionMark(state.selectedReport, q, nextStatus);
      state.selectedQuestions = result.questions;
      state.selectedReport.totalQuestions = result.total;
      state.selectedReport.correctCount = result.correct;
      state.selectedReport.wrongCount = result.wrong;
      state.selectedReport.skippedCount = result.skipped;
      state.selectedReport.accuracyPercent = result.accuracy;
      const idx = state.reports.findIndex((r) => r._id === state.selectedReport._id);
      if (idx >= 0) state.reports[idx] = { ...state.selectedReport };
      render();
    } catch (err) {
      setBanner('error', err.message || 'Could not update question mark.');
    }
  }

  async function exportSelectedPdf(mode) {
    if (!state.selectedReport) return;
    try {
      const res = await api.exportPdf({
        ...state.selectedReport,
        questions: state.selectedQuestions
      }, mode);
      if (res && res.ok) {
        setBanner('success', mode === 'print' ? 'Sent report to Windows printer.' : `Saved PDF to ${res.filePath}`);
      }
    } catch (err) {
      setBanner('error', err.message || 'PDF export failed.');
    }
  }

  async function runAnalyze() {
    if (!state.qpPdf) {
      setBanner('error', 'Select a Question Paper PDF first.');
      return;
    }
    state.analyzing = true;
    render();
    try {
      const prompt = [
        'Analyze the attached exam question paper PDF (and answer key PDF if provided).',
        'Return ONLY valid JSON with this exact schema:',
        '{"summaryInsight":"string","weakTopics":[{"topic":"string","reason":"string"}],"studyPlan":[{"title":"string","action":"string"}],"questions":[{"questionNumber":1,"questionSummary":"string","topic":"string","difficulty":"Medium","officialAnswer":"A","explanation":"string"}]}',
        `Subject hint: ${state.analyzeSubject || 'General'}.`
      ].join('\n');
      const parts = [state.qpPdf];
      if (state.akPdf) parts.push(state.akPdf);
      const raw = await db.askGemini(prompt, parts);
      const match = raw.match(/\{[\s\S]*\}/);
      const parsed = match ? JSON.parse(match[0]) : { summaryInsight: raw, questions: [] };
      const created = await db.createReport({
        title: state.analyzeTitle.trim() || state.qpPdf.name.replace(/\.pdf$/i, ''),
        subject: state.analyzeSubject.trim() || 'General',
        questionPaperName: state.qpPdf.name,
        answerKeyName: state.akPdf ? state.akPdf.name : '',
        summaryInsight: parsed.summaryInsight || '',
        weakTopics: Array.isArray(parsed.weakTopics) ? parsed.weakTopics : [],
        studyPlan: Array.isArray(parsed.studyPlan) ? parsed.studyPlan : [],
        questions: Array.isArray(parsed.questions) ? parsed.questions : [],
        aiEngineUsed: 'Gemini 2.5 Flash (Windows)'
      });
      state.reports.unshift(created);
      state.qpPdf = null;
      state.akPdf = null;
      state.analyzeTitle = '';
      state.tab = 'reports';
      setBanner('success', 'Report generated and synced to Firestore.');
      await openReport(created);
    } catch (err) {
      setBanner('error', err.message || 'Analysis failed.');
    } finally {
      state.analyzing = false;
      render();
    }
  }

  async function sendChatMessage() {
    const text = state.chatInput.trim();
    if (!text || state.chatSending) return;
    state.chatSending = true;
    state.chatInput = '';
    render();
    try {
      const userMsg = await db.saveChatMessage('USER', text, 'Windows Desktop');
      state.chats.push(userMsg);
      render();

      const reply = await db.askGemini(
        `You are ExamPulse AI study coach. Answer concisely and helpfully for a student preparing for exams.\n\nQuestion: ${text}`,
        []
      );
      const aiMsg = await db.saveChatMessage('MODEL', reply, 'Gemini 2.5 Flash (Windows)');
      state.chats.push(aiMsg);
    } catch (err) {
      setBanner('error', err.message || 'Could not send message.');
    } finally {
      state.chatSending = false;
      render();
    }
  }

  async function openUpdatesModal() {
    state.modal = 'updates';
    state.releaseLoading = true;
    state.releaseError = '';
    render();
    try {
      if (state.user) {
        state.releaseInfo = await db.checkLatestRelease();
      } else {
        state.releaseError = 'Sign in with Google first to check Firestore app_config/latest_release.';
      }
    } catch (err) {
      state.releaseError = err.message || 'Could not check updates.';
    } finally {
      state.releaseLoading = false;
      render();
    }
  }

  function buildScoreGraphSvg(reports) {
    const pts = reports
      .slice()
      .sort((a, b) => Number(a.testDateMillis || 0) - Number(b.testDateMillis || 0))
      .slice(-10);
    const svgNS = 'http://www.w3.org/2000/svg';
    const svg = document.createElementNS(svgNS, 'svg');
    svg.setAttribute('viewBox', '0 0 600 170');

    const w = 600;
    const h = 170;
    const padX = 36;
    const padY = 20;
    const plotW = w - padX * 2;
    const plotH = h - padY * 2;

    for (let g = 0; g <= 4; g += 1) {
      const y = padY + (plotH * g) / 4;
      const line = document.createElementNS(svgNS, 'line');
      line.setAttribute('x1', String(padX));
      line.setAttribute('x2', String(w - padX));
      line.setAttribute('y1', String(y));
      line.setAttribute('y2', String(y));
      line.setAttribute('stroke', '#25386B');
      line.setAttribute('stroke-width', '1');
      svg.appendChild(line);

      const label = document.createElementNS(svgNS, 'text');
      label.setAttribute('x', '4');
      label.setAttribute('y', String(y + 4));
      label.setAttribute('fill', '#6B7FA6');
      label.setAttribute('font-size', '10');
      label.textContent = `${100 - g * 25}%`;
      svg.appendChild(label);
    }

    if (pts.length > 0) {
      const coords = pts.map((r, idx) => {
        const x = pts.length === 1 ? padX + plotW / 2 : padX + (plotW * idx) / (pts.length - 1);
        const pct = Math.max(0, Math.min(100, Number(r.accuracyPercent || 0)));
        const y = padY + plotH - (pct / 100) * plotH;
        return { x, y, pct };
      });
      const poly = document.createElementNS(svgNS, 'polyline');
      poly.setAttribute('fill', 'none');
      poly.setAttribute('stroke', '#00E5FF');
      poly.setAttribute('stroke-width', '3');
      poly.setAttribute('points', coords.map((c) => `${c.x},${c.y}`).join(' '));
      svg.appendChild(poly);

      for (const c of coords) {
        const dot = document.createElementNS(svgNS, 'circle');
        dot.setAttribute('cx', String(c.x));
        dot.setAttribute('cy', String(c.y));
        dot.setAttribute('r', '5');
        dot.setAttribute('fill', '#050A17');
        dot.setAttribute('stroke', '#00E5FF');
        dot.setAttribute('stroke-width', '2.5');
        svg.appendChild(dot);
      }
    }
    return svg;
  }

  function renderSetupModal() {
    const cfg = state.config || {};
    const fields = {};
    const makeInput = (key, label, value, type) => {
      const inp = el('input', { className: 'input mono', type: type || 'text', value: value || '' });
      fields[key] = inp;
      return el('div', {}, [el('label', { className: 'field-label' }, [label]), inp]);
    };

    return el('div', { className: 'modal-backdrop', onClick: (e) => { if (e.target === e.currentTarget) { state.modal = null; render(); } } }, [
      el('div', { className: 'modal' }, [
        el('div', { className: 'row-between' }, [
          el('div', {}, [
            el('div', { className: 'card-title' }, ['Firebase & Google OAuth Setup']),
            el('div', { className: 'tiny' }, ['Connected to gen-lang-client-0059492322 (named database)'])
          ]),
          el('button', { className: 'btn', onClick: () => { state.modal = null; render(); } }, ['Close'])
        ]),
        makeInput('firebaseProjectId', 'Firebase Project ID', cfg.firebaseProjectId),
        makeInput('firebaseDatabaseId', 'Named Firestore Database ID', cfg.firebaseDatabaseId),
        makeInput('firebaseWebApiKey', 'Firebase Web API Key (from Firebase Console → Project Settings)', cfg.firebaseWebApiKey, 'password'),
        makeInput('googleOAuthClientId', 'Google OAuth Client ID (Desktop app type)', cfg.googleOAuthClientId),
        makeInput('googleOAuthClientSecret', 'Google OAuth Client Secret (optional for Desktop PKCE)', cfg.googleOAuthClientSecret, 'password'),
        makeInput('geminiApiKey', 'Gemini API Key (optional, for Analyze & Ask AI)', cfg.geminiApiKey, 'password'),
        el('div', { className: 'row-between' }, [
          el('span', { className: 'tiny' }, ['Stored locally on this PC only; never committed.']),
          el('button', {
            className: 'btn btn-primary',
            onClick: async () => {
              const next = {};
              for (const [k, inp] of Object.entries(fields)) next[k] = inp.value.trim();
              state.config = await api.saveConfig(next);
              db.configure(state.config, state.meta);
              state.modal = null;
              setBanner('success', 'Setup saved.');
            }
          }, ['Save Setup'])
        ])
      ])
    ]);
  }

  function renderAccountModal() {
    return el('div', { className: 'modal-backdrop', onClick: (e) => { if (e.target === e.currentTarget) { state.modal = null; render(); } } }, [
      el('div', { className: 'modal' }, [
        el('div', { className: 'row-between' }, [
          el('div', {}, [
            el('div', { className: 'card-title' }, [state.user.displayName || 'Account']),
            el('div', { className: 'muted' }, [state.user.email || ''])
          ]),
          el('button', { className: 'btn', onClick: () => { state.modal = null; render(); } }, ['Close'])
        ]),
        el('div', { className: 'card-elevated row-between' }, [
          el('div', {}, [
            el('div', { style: 'font-weight:700;' }, ['On-Open Cloud Sync']),
            el('div', { className: 'tiny' }, [`Last synced: ${formatTime(state.lastSyncedAt)} • Zero background polling`])
          ]),
          el('button', {
            className: 'btn btn-primary',
            disabled: state.syncing,
            onClick: () => syncAllData(false)
          }, [state.syncing ? 'Syncing…' : 'Sync Now'])
        ]),
        el('div', { className: 'card-elevated row-between' }, [
          el('div', {}, [
            el('div', { style: 'font-weight:700;' }, ['Show Score Trend Graph']),
            el('div', { className: 'tiny' }, ['Hidden by default until turned on. Syncs with Android.'])
          ]),
          el('button', {
            className: state.showScoreGraph ? 'btn btn-correct' : 'btn',
            onClick: async () => {
              const next = !state.showScoreGraph;
              state.showScoreGraph = next;
              render();
              try {
                await db.saveShowScoreGraph(next);
              } catch (err) {
                setBanner('error', err.message || 'Could not update preference.');
              }
            }
          }, [state.showScoreGraph ? 'Visible' : 'Hidden'])
        ]),
        el('div', { className: 'col' }, [
          el('div', { className: 'card-title' }, [`Active Devices (${state.sessions.length})`]),
          ...state.sessions.map((s) => {
            const devId = s._id || s.deviceId;
            const isMine = devId === state.meta.deviceId;
            return el('div', { className: 'card-elevated row-between' }, [
              el('div', {}, [
                el('div', { style: 'font-weight:700;' }, [s.deviceName || devId]),
                el('div', { className: 'tiny' }, [isMine ? 'This Windows PC • Active' : 'Logged on'])
              ]),
              el('button', {
                className: 'btn btn-danger',
                onClick: async () => {
                  if (isMine) {
                    await signOutLocal('');
                  } else {
                    await db.signOutDevice(devId);
                    await syncAllData(true);
                  }
                }
              }, ['Log out'])
            ]);
          })
        ]),
        el('button', { className: 'btn btn-danger', onClick: () => signOutLocal('') }, ['Sign Out This Device'])
      ])
    ]);
  }

  function renderUpdatesModal() {
    const info = state.releaseInfo;
    return el('div', { className: 'modal-backdrop', onClick: (e) => { if (e.target === e.currentTarget) { state.modal = null; render(); } } }, [
      el('div', { className: 'modal' }, [
        el('div', { className: 'row-between' }, [
          el('div', {}, [
            el('div', { className: 'card-title' }, ['App Update']),
            el('div', { className: 'brand-sub' }, ['AnshSoni Developer'])
          ]),
          el('button', { className: 'btn', onClick: () => { state.modal = null; render(); } }, ['Close'])
        ]),
        el('div', { className: 'card-elevated row-between' }, [
          el('span', { className: 'muted' }, ['Installed Windows Version']),
          el('span', { className: 'mono', style: 'font-weight:700;' }, [`v${state.meta.version}`])
        ]),
        state.releaseLoading
          ? el('div', { className: 'muted' }, ['Checking Firestore app_config/latest_release…'])
          : state.releaseError
            ? el('div', { className: 'alert alert-error' }, [state.releaseError])
            : info
              ? el('div', { className: 'col' }, [
                  el('div', { className: 'card-elevated col' }, [
                    el('div', { className: 'row-between' }, [
                      el('strong', {}, [`Latest Windows: v${info.windowsVersionName || info.latestVersionName || state.meta.version}`]),
                      info.windowsExeUrl ? el('span', { className: 'badge badge-green' }, ['EXE Ready']) : el('span', { className: 'badge badge-amber' }, ['No EXE URL'])
                    ]),
                    el('div', { className: 'muted' }, [info.windowsNotes || info.releaseNotes || 'Same Firebase database & Google Sign-In.'])
                  ]),
                  info.windowsExeUrl
                    ? el('button', { className: 'btn btn-primary', onClick: () => api.openHttpsUrl(info.windowsExeUrl) }, ['Download Latest Windows (.exe)'])
                    : null,
                  info.apkUrl
                    ? el('button', { className: 'btn', onClick: () => api.openHttpsUrl(info.apkUrl) }, ['Download Android (.apk)'])
                    : null
                ])
              : el('div', { className: 'alert alert-info' }, ['No app_config/latest_release document found yet in Firestore.'])
      ])
    ]);
  }

  function renderAuthScreen() {
    const configured = db.hasFirebaseConfig() && Boolean(state.config && state.config.googleOAuthClientId);
    return el('div', { className: 'auth-screen' }, [
      el('div', { className: 'auth-card' }, [
        el('div', { className: 'row' }, [
          el('div', { className: 'brand-dot' }, ['EP']),
          el('div', {}, [
            el('div', { style: 'font-size:22px;font-weight:800;' }, ['ExamPulse AI']),
            el('div', { className: 'brand-sub' }, ['Windows Desktop • AnshSoni Developer'])
          ])
        ]),
        el('div', { className: 'muted' }, [
          'Sign in with the same Google account as your Android app to sync reports, question marks, chapters, Ask AI chats, and active devices.'
        ]),
        state.banner ? el('div', { className: `alert alert-${state.banner.type}` }, [state.banner.text]) : null,
        !configured
          ? el('div', { className: 'alert alert-info' }, [
              'First-time setup: add your Firebase Web API Key and Google OAuth Client ID (Desktop app) for project gen-lang-client-0059492322.'
            ])
          : null,
        el('button', {
          className: configured ? 'btn btn-primary' : 'btn btn-indigo',
          style: 'min-height:48px;font-size:15px;',
          onClick: configured ? handleGoogleSignIn : () => { state.modal = 'setup'; render(); }
        }, [configured ? 'Sign in with Google' : 'Configure Firebase & Google OAuth']),
        el('div', { className: 'row-between' }, [
          el('button', { className: 'btn', onClick: () => { state.modal = 'setup'; render(); } }, ['Connection Setup']),
          el('span', { className: 'tiny mono' }, [`v${state.meta.version}`])
        ])
      ]),
      state.modal === 'setup' ? renderSetupModal() : null
    ]);
  }

  function renderAnalyzeView() {
    const titleInp = el('input', {
      className: 'input',
      placeholder: 'Test title (e.g., Physics Mock Test #4)',
      value: state.analyzeTitle,
      onInput: (e) => { state.analyzeTitle = e.target.value; }
    });
    const subjectInp = el('input', {
      className: 'input',
      placeholder: 'Subject (e.g., Physics, Chemistry, Maths)',
      value: state.analyzeSubject,
      onInput: (e) => { state.analyzeSubject = e.target.value; }
    });

    return el('div', { className: 'col', style: 'gap:18px;' }, [
      state.showScoreGraph
        ? el('div', { className: 'card' }, [
            el('div', { className: 'row-between' }, [
              el('div', { className: 'card-title' }, ['Overall Score Trend']),
              el('span', { className: 'badge' }, [`${state.reports.length} Reports`])
            ]),
            el('div', { className: 'chart-wrap' }, [buildScoreGraphSvg(state.reports)])
          ])
        : el('div', { className: 'card row-between' }, [
            el('div', {}, [
              el('div', { className: 'card-title' }, ['Score Trend Graph is hidden']),
              el('div', { className: 'muted' }, ['Enable it anytime inside Account & Devices (matches Android preference).'])
            ]),
            el('button', { className: 'btn', onClick: () => { state.modal = 'account'; render(); } }, ['Open Settings'])
          ]),
      el('div', { className: 'card col' }, [
        el('div', { className: 'card-title' }, ['Analyze Exam PDFs']),
        el('div', { className: 'grid-2' }, [
          el('div', {}, [el('label', { className: 'field-label' }, ['Test Title']), titleInp]),
          el('div', {}, [el('label', { className: 'field-label' }, ['Subject']), subjectInp])
        ]),
        el('div', { className: 'grid-2' }, [
          el('button', {
            className: state.qpPdf ? 'btn btn-correct' : 'btn',
            style: 'min-height:54px;',
            onClick: async () => {
              try {
                const picked = await api.pickPdf();
                if (picked) { state.qpPdf = picked; render(); }
              } catch (err) { setBanner('error', err.message); }
            }
          }, [state.qpPdf ? `Question Paper: ${state.qpPdf.name}` : 'Select Question Paper PDF']),
          el('button', {
            className: state.akPdf ? 'btn btn-correct' : 'btn',
            style: 'min-height:54px;',
            onClick: async () => {
              try {
                const picked = await api.pickPdf();
                if (picked) { state.akPdf = picked; render(); }
              } catch (err) { setBanner('error', err.message); }
            }
          }, [state.akPdf ? `Answer Key: ${state.akPdf.name}` : 'Select Answer Key PDF (Optional)'])
        ]),
        el('div', { className: 'row-between' }, [
          el('span', { className: 'tiny' }, ['Uses your configured Gemini API key (Setup) and saves directly to Firestore.']),
          el('button', {
            className: 'btn btn-primary',
            disabled: state.analyzing,
            onClick: runAnalyze
          }, [state.analyzing ? 'Analyzing PDFs…' : 'Generate Weakness Report'])
        ])
      ])
    ]);
  }

  function renderReportsView() {
    if (state.selectedReport) {
      const r = state.selectedReport;
      return el('div', { className: 'col', style: 'gap:16px;' }, [
        el('div', { className: 'row-between wrap' }, [
          el('div', { className: 'row' }, [
            el('button', { className: 'btn', onClick: () => { state.selectedReport = null; state.selectedQuestions = []; render(); } }, ['← Back']),
            el('div', {}, [
              el('div', { style: 'font-size:18px;font-weight:800;' }, [r.title || 'Report']),
              el('div', { className: 'tiny' }, [r.subject || 'General'])
            ])
          ]),
          el('div', { className: 'row' }, [
            el('button', { className: 'btn btn-primary', onClick: () => exportSelectedPdf('save') }, ['Export A4 PDF']),
            el('button', { className: 'btn', onClick: () => exportSelectedPdf('print') }, ['Print'])
          ])
        ]),
        el('div', { className: 'grid-stats' }, [
          el('div', { className: 'stat-box' }, [el('div', { className: 'stat-label' }, ['Accuracy']), el('div', { className: 'stat-value', style: 'color:var(--cyan);' }, [`${Number(r.accuracyPercent || 0).toFixed(1)}%`])]),
          el('div', { className: 'stat-box' }, [el('div', { className: 'stat-label' }, ['Total']), el('div', { className: 'stat-value' }, [String(r.totalQuestions || 0)])]),
          el('div', { className: 'stat-box' }, [el('div', { className: 'stat-label' }, ['Correct']), el('div', { className: 'stat-value', style: 'color:var(--green);' }, [String(r.correctCount || 0)])]),
          el('div', { className: 'stat-box' }, [el('div', { className: 'stat-label' }, ['Wrong']), el('div', { className: 'stat-value', style: 'color:var(--red);' }, [String(r.wrongCount || 0)])]),
          el('div', { className: 'stat-box' }, [el('div', { className: 'stat-label' }, ['Skipped']), el('div', { className: 'stat-value', style: 'color:var(--slate);' }, [String(r.skippedCount || 0)])])
        ]),
        r.summaryInsight ? el('div', { className: 'card' }, [el('div', { className: 'card-title' }, ['Summary Insight']), el('div', { className: 'muted' }, [r.summaryInsight])]) : null,
        el('div', { className: 'card col' }, [
          el('div', { className: 'card-title' }, [`Questions (${state.selectedQuestions.length})`]),
          ...state.selectedQuestions.map((q) => {
            const st = String(q.markStatus || 'UNMARKED').toUpperCase();
            return el('div', { className: 'question-row' }, [
              el('div', { style: 'flex:1;' }, [
                el('div', { className: 'row' }, [
                  el('span', { className: 'badge' }, [`Q${q.questionNumber || ''}`]),
                  el('strong', {}, [q.topic || 'General']),
                  q.officialAnswer ? el('span', { className: 'tiny mono' }, [`Ans: ${q.officialAnswer}`]) : null
                ]),
                el('div', { className: 'muted', style: 'margin-top:6px;' }, [q.questionSummary || ''])
              ]),
              el('div', { className: 'row' }, [
                el('button', { className: st === 'CORRECT' ? 'btn btn-correct' : 'btn', onClick: () => markQuestion(q, 'CORRECT') }, ['Correct']),
                el('button', { className: st === 'WRONG' ? 'btn btn-danger' : 'btn', onClick: () => markQuestion(q, 'WRONG') }, ['Wrong']),
                el('button', { className: 'btn', onClick: () => markQuestion(q, 'UNMARKED') }, ['Reset'])
              ])
            ]);
          })
        ])
      ]);
    }

    if (state.reports.length === 0) {
      return el('div', { className: 'card' }, [
        el('div', { className: 'card-title' }, ['No reports synced yet']),
        el('div', { className: 'muted' }, ['Analyze PDFs here or click Sync Now after saving a report on Android.'])
      ]);
    }

    return el('div', { className: 'grid-2' }, state.reports.map((r) =>
      el('div', { className: 'card report-card', onClick: () => openReport(r) }, [
        el('div', { className: 'row-between' }, [
          el('div', { className: 'card-title', style: 'margin:0;' }, [r.title || 'Untitled Report']),
          el('span', { className: 'badge badge-green' }, [`${Number(r.accuracyPercent || 0).toFixed(1)}%`])
        ]),
        el('div', { className: 'tiny' }, [r.subject || 'General']),
        el('div', { className: 'row' }, [
          el('span', { className: 'badge badge-green' }, [`✓ ${r.correctCount || 0}`]),
          el('span', { className: 'badge badge-red' }, [`✗ ${r.wrongCount || 0}`]),
          el('span', { className: 'badge' }, [`Total ${r.totalQuestions || 0}`])
        ])
      ])
    ));
  }

  function renderReviewView() {
    const chName = el('input', { className: 'input', placeholder: 'Chapter Name (e.g., Electrostatics)' });
    const chSub = el('input', { className: 'input', placeholder: 'Subject (e.g., Physics)', value: 'Physics' });
    const chWeak = el('input', { className: 'input', placeholder: 'Weak topics to revise' });

    return el('div', { className: 'col', style: 'gap:16px;' }, [
      el('div', { className: 'card col' }, [
        el('div', { className: 'card-title' }, ['Add / Update Chapter Review']),
        el('div', { className: 'grid-2' }, [chName, chSub]),
        chWeak,
        el('div', { className: 'row-between' }, [
          el('span', { className: 'tiny' }, ['Synced to users/{uid}/chapter_reviews']),
          el('button', {
            className: 'btn btn-primary',
            onClick: async () => {
              if (!chName.value.trim()) { setBanner('error', 'Enter a chapter name.'); return; }
              try {
                const saved = await db.saveChapterReview({
                  chapterName: chName.value.trim(),
                  subject: chSub.value.trim() || 'Physics',
                  weakTopics: chWeak.value.trim()
                });
                const idx = state.chapters.findIndex((c) => c._id === saved._id);
                if (idx >= 0) state.chapters[idx] = saved;
                else state.chapters.unshift(saved);
                setBanner('success', 'Chapter saved to cloud.');
              } catch (err) {
                setBanner('error', err.message);
              }
            }
          }, ['Save Chapter'])
        ])
      ]),
      el('div', { className: 'grid-2' }, state.chapters.map((ch) =>
        el('div', { className: 'card col' }, [
          el('div', { className: 'row-between' }, [
            el('strong', {}, [ch.chapterName || 'Chapter']),
            el('span', { className: 'badge' }, [ch.subject || 'General'])
          ]),
          el('div', { className: 'muted' }, [ch.weakTopics || ch.reviseTopics || 'No weak topics logged yet.'])
        ])
      ))
    ]);
  }

  function renderAskAiView() {
    const input = el('textarea', {
      className: 'textarea',
      placeholder: 'Ask anything about your studies or test mistakes…',
      value: state.chatInput,
      onInput: (e) => { state.chatInput = e.target.value; }
    });
    return el('div', { className: 'card col', style: 'flex:1;min-height:0;' }, [
      el('div', { className: 'chat-log' }, state.chats.length === 0
        ? [el('div', { className: 'muted' }, ['No chat messages yet. Ask a question to sync with Android.'])]
        : state.chats.map((m) =>
            el('div', { className: m.role === 'USER' ? 'bubble bubble-user' : 'bubble bubble-model' }, [m.content || ''])
          )
      ),
      el('div', { className: 'row', style: 'align-items:stretch;' }, [
        el('div', { style: 'flex:1;' }, [input]),
        el('button', {
          className: 'btn btn-primary',
          disabled: state.chatSending,
          onClick: sendChatMessage
        }, [state.chatSending ? 'Sending…' : 'Send'])
      ])
    ]);
  }

  function render() {
    const root = document.getElementById('app');
    root.textContent = '';

    if (state.loading) {
      root.appendChild(el('div', { className: 'auth-screen' }, [el('div', { className: 'muted' }, ['Starting ExamPulse AI…'])]));
      return;
    }

    if (!state.user) {
      root.appendChild(renderAuthScreen());
      return;
    }

    const navItems = [
      { id: 'analyze', label: 'Analyze' },
      { id: 'reports', label: `Reports (${state.reports.length})` },
      { id: 'review', label: 'Review Chapters' },
      { id: 'ask_ai', label: 'Ask AI' }
    ];

    let bodyNode = null;
    if (state.tab === 'analyze') bodyNode = renderAnalyzeView();
    else if (state.tab === 'reports') bodyNode = renderReportsView();
    else if (state.tab === 'review') bodyNode = renderReviewView();
    else bodyNode = renderAskAiView();

    const shell = el('div', { className: 'shell' }, [
      el('aside', { className: 'sidebar' }, [
        el('div', { className: 'brand' }, [
          el('div', { className: 'brand-dot' }, ['EP']),
          el('div', {}, [
            el('div', { className: 'brand-title' }, ['ExamPulse AI']),
            el('div', { className: 'brand-sub' }, ['Windows Desktop'])
          ])
        ]),
        el('div', { className: 'nav-list' }, navItems.map((item) =>
          el('button', {
            className: state.tab === item.id ? 'nav-btn active' : 'nav-btn',
            onClick: () => { state.tab = item.id; state.selectedReport = null; render(); }
          }, [item.label])
        )),
        el('div', { className: 'sidebar-footer' }, [
          el('button', { className: 'btn', onClick: openUpdatesModal }, ['Updates']),
          el('button', { className: 'btn', onClick: () => { state.modal = 'setup'; render(); } }, ['Setup Keys']),
          el('div', { className: 'tiny', style: 'text-align:center;' }, ['AnshSoni Developer'])
        ])
      ]),
      el('main', { className: 'main' }, [
        el('header', { className: 'topbar' }, [
          el('div', { className: 'topbar-title' }, [
            state.tab === 'analyze' ? 'Analyze' :
            state.tab === 'reports' ? 'Reports' :
            state.tab === 'review' ? 'Review Chapters' : 'Ask AI'
          ]),
          el('div', { className: 'topbar-actions' }, [
            el('button', { className: 'btn btn-pill', disabled: state.syncing, onClick: () => syncAllData(false) }, [state.syncing ? 'Syncing…' : 'Sync Now']),
            el('button', { className: 'btn btn-pill', onClick: () => { state.modal = 'account'; render(); } }, [`${state.sessions.length || 1} On`])
          ])
        ]),
        el('div', { className: 'content' }, [
          state.banner ? el('div', { className: `alert alert-${state.banner.type} row-between` }, [
            el('span', {}, [state.banner.text]),
            el('button', { className: 'btn', style: 'min-height:30px;padding:0 10px;', onClick: () => { state.banner = null; render(); } }, ['Dismiss'])
          ]) : null,
          bodyNode
        ])
      ])
    ]);

    root.appendChild(shell);
    if (state.modal === 'account') root.appendChild(renderAccountModal());
    if (state.modal === 'updates') root.appendChild(renderUpdatesModal());
    if (state.modal === 'setup') root.appendChild(renderSetupModal());
  }

  init();
})();
