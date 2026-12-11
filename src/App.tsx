import React, { useEffect, useState } from 'react';
import { SAMPLE_SCENES, type SampleScene } from './demoData.ts';
import { AskModal, PanelSheet, type PanelState } from './components/PanelSheet.tsx';
import { SettingsView } from './components/SettingsView.tsx';
import {
  buildScreenFromScene,
  SimulatorView,
  type UploadedScreenshot,
} from './components/SimulatorView.tsx';
import { SparkleIcon } from './components/Icons.tsx';
import {
  DEFAULT_SETTINGS,
  getMatchMemory,
  loadSettings,
  mergeLearnedProfile,
  saveSettings,
} from './store.ts';
import {
  formatCost,
  GEMINI_MODELS,
  matchKey,
  TONES,
  type AboutMe,
  type Answer,
  type CapturedScreen,
  type ChatLine,
  type LearnMode,
  type ProfileAnalysis,
  type Reply,
  type Suggestions,
  type SuggestRequest,
  type ToneId,
  type TweakId,
  type WingmanSettings,
} from './types.ts';

type Tab = 'simulator' | 'settings';

interface AskDialogState {
  kind: 'INTENT' | 'NOTES';
  title: string;
  initialValue: string;
}

export const App: React.FC = () => {
  const [settings, setSettings] = useState<WingmanSettings>(() => loadSettings());
  const [tab, setTab] = useState<Tab>('simulator');
  const [toast, setToast] = useState<string | null>(null);

  // Simulator state
  const [scene, setScene] = useState<SampleScene>(SAMPLE_SCENES[0]);
  const [messages, setMessages] = useState<ChatLine[]>(SAMPLE_SCENES[0].messages);
  const [screenshot, setScreenshot] = useState<UploadedScreenshot | null>(null);
  const [draftText, setDraftText] = useState('');
  const [bubbleSnoozed, setBubbleSnoozed] = useState(false);

  // Panel controller state
  const [panelState, setPanelState] = useState<PanelState | null>(null);
  const [beforeMenu, setBeforeMenu] = useState<PanelState | null>(null);
  const [forceDemoSession, setForceDemoSession] = useState(false);
  const [currentScreen, setCurrentScreen] = useState<CapturedScreen | null>(null);
  const [lastResult, setLastResult] = useState<Suggestions | null>(null);
  const [lastReplies, setLastReplies] = useState<Reply[]>([]);
  const [lastFooter, setLastFooter] = useState('');
  const [request, setRequest] = useState<SuggestRequest>({
    count: settings.replyCount,
    tone: settings.tone,
    towardDate: settings.towardDate,
    intent: '',
    thinkHarder: settings.thinkHarder,
  });
  const [askDialog, setAskDialog] = useState<AskDialogState | null>(null);
  const [retryAction, setRetryAction] = useState<(() => void) | null>(null);

  useEffect(() => {
    saveSettings(settings);
    document.documentElement.classList.toggle('dark', settings.darkMode);
  }, [settings]);

  const showToast = (msg: string) => {
    setToast(msg);
    window.setTimeout(() => {
      setToast((prev) => (prev === msg ? null : prev));
    }, 3200);
  };

  const updateSettings = (patch: Partial<WingmanSettings>) => {
    setSettings((prev) => ({ ...prev, ...patch }));
  };

  const updateMe = (patch: Partial<WingmanSettings['me']>) => {
    setSettings((prev) => ({ ...prev, me: { ...prev.me, ...patch } }));
  };

  const recordAnswer = (answer: Answer<unknown>) => {
    if (answer.isDemo) return;
    setSettings((prev) => ({
      ...prev,
      spendMicros: prev.spendMicros + Math.round(answer.cost * 1_000_000),
      reads: prev.reads + 1,
    }));
  };

  const footerFor = (answer: Answer<unknown>) => {
    if (answer.isDemo) return 'Demo: sample data. Nothing was read or sent.';
    const label =
      GEMINI_MODELS.find((m) => m.id === answer.model)?.label.split(' (')[0] ?? answer.model;
    return `${formatCost(answer.cost)} · ${label}`;
  };

  const runSuggest = async (
    screen: CapturedScreen,
    convo: ChatLine[],
    req: SuggestRequest,
    loadingMessage: string,
    isDemoOverride: boolean
  ) => {
    setCurrentScreen(screen);
    setRequest(req);
    setPanelState({ kind: 'loading', message: loadingMessage });
    setRetryAction(() => () => runSuggest(screen, convo, req, loadingMessage, isDemoOverride));

    try {
      const mKey = matchKey(screen.app, screen.title);
      const memory = getMatchMemory(settings, mKey);
      const resp = await fetch('/api/suggest', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          me: settings.me,
          memory,
          screen,
          request: req,
          model: settings.model,
          conversation: convo,
          forceDemo: isDemoOverride,
        }),
      });
      if (!resp.ok) {
        const err = (await resp.json().catch(() => ({}))) as { error?: string };
        throw new Error(err.error || 'Could not get suggestions.');
      }
      const answer = (await resp.json()) as Answer<Suggestions>;
      recordAnswer(answer);
      const foot = footerFor(answer);
      const matchName = answer.data.matchName || screen.title;
      const hasNotes = Boolean(getMatchMemory(settings, matchKey(screen.app, matchName))?.notes);

      setLastResult(answer.data);
      setLastReplies(answer.data.replies);
      setLastFooter(foot);
      setPanelState({
        kind: 'replies',
        result: answer.data,
        replies: answer.data.replies,
        request: req,
        busyIndex: -1,
        footer: foot,
        matchName,
        hasNotes,
      });
    } catch (err) {
      setPanelState({
        kind: 'failed',
        message: err instanceof Error ? err.message : 'Something went wrong.',
        canRetry: true,
        showSettings: true,
      });
    }
  };

  const handleOpenDemo = () => {
    setForceDemoSession(true);
    const demoScene = SAMPLE_SCENES[0];
    const req: SuggestRequest = {
      count: settings.replyCount,
      tone: settings.tone,
      towardDate: settings.towardDate,
      intent: '',
      thinkHarder: settings.thinkHarder,
    };
    const screen = buildScreenFromScene(demoScene, demoScene.messages);
    runSuggest(screen, demoScene.messages, req, 'Reading the chat…', true);
  };

  const handleBubbleTap = (screen: CapturedScreen, convo: ChatLine[]) => {
    setForceDemoSession(false);
    const req: SuggestRequest = {
      count: settings.replyCount,
      tone: settings.tone,
      towardDate: settings.towardDate,
      intent: '',
      thinkHarder: settings.thinkHarder,
    };
    runSuggest(screen, convo, req, 'Reading the chat…', false);
  };

  const handleBubbleLongPress = () => {
    setForceDemoSession(false);
    setBeforeMenu(null);
    setPanelState({ kind: 'menu', canGoBack: false });
  };

  const handleUse = (text: string) => {
    if (tab === 'simulator' && !forceDemoSession) {
      setDraftText(text);
      showToast('Added to the message box. Check it, then tap Send.');
    } else {
      navigator.clipboard?.writeText(text).catch(() => {});
      showToast("Demo: in the dating app, Use puts this straight into the message box. It's copied for now.");
    }
    setPanelState(null);
  };

  const handleCopy = (text: string) => {
    navigator.clipboard?.writeText(text).catch(() => {});
    showToast('Copied');
  };

  const handleTweak = async (index: number, tweak: TweakId) => {
    if (!panelState || panelState.kind !== 'replies') return;
    const target = lastReplies[index];
    if (!target) return;

    setPanelState({ ...panelState, busyIndex: index });
    try {
      const resp = await fetch('/api/tweak', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          me: settings.me,
          reply: target.text,
          tweak,
          conversation: lastResult?.conversation ?? messages,
          model: settings.model,
          forceDemo: forceDemoSession,
        }),
      });
      if (!resp.ok) {
        const err = (await resp.json().catch(() => ({}))) as { error?: string };
        throw new Error(err.error || 'Couldn’t rewrite that one.');
      }
      const answer = (await resp.json()) as Answer<string>;
      recordAnswer(answer);
      const updated = lastReplies.map((r, i) => (i === index ? { ...r, text: answer.data } : r));
      setLastReplies(updated);
      setPanelState((prev) =>
        prev && prev.kind === 'replies' ? { ...prev, replies: updated, busyIndex: -1 } : prev
      );
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Couldn’t rewrite that one.');
      setPanelState((prev) =>
        prev && prev.kind === 'replies' ? { ...prev, busyIndex: -1 } : prev
      );
    }
  };

  const handleTone = (tone: ToneId) => {
    if (tone === request.tone || !currentScreen) return;
    const nextReq = { ...request, tone };
    if (!forceDemoSession) updateSettings({ tone });
    const toneLabel = TONES.find((t) => t.id === tone)?.label.toLowerCase() ?? 'new';
    runSuggest(currentScreen, messages, nextReq, `Writing ${toneLabel} replies…`, forceDemoSession);
  };

  const handleToggleDate = () => {
    if (!currentScreen) return;
    const nextReq = { ...request, towardDate: !request.towardDate };
    if (!forceDemoSession) updateSettings({ towardDate: nextReq.towardDate });
    runSuggest(
      currentScreen,
      messages,
      nextReq,
      nextReq.towardDate ? 'Steering toward a date…' : 'Writing replies…',
      forceDemoSession
    );
  };

  const handleToggleThinkHarder = () => {
    if (!currentScreen) return;
    const nextReq = { ...request, thinkHarder: !request.thinkHarder };
    if (!forceDemoSession) updateSettings({ thinkHarder: nextReq.thinkHarder });
    runSuggest(
      currentScreen,
      messages,
      nextReq,
      nextReq.thinkHarder ? 'Thinking harder…' : 'Writing replies…',
      forceDemoSession
    );
  };

  const handleAnalyzeProfile = async () => {
    const screen = currentScreen ?? buildScreenFromScene(scene, messages, screenshot);
    setPanelState({ kind: 'loading', message: 'Reading the profile…' });
    setRetryAction(() => () => handleAnalyzeProfile());
    try {
      const resp = await fetch('/api/profile', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          me: settings.me,
          screens: [screen],
          model: settings.model,
          forceDemo: forceDemoSession,
        }),
      });
      if (!resp.ok) {
        const err = (await resp.json().catch(() => ({}))) as { error?: string };
        throw new Error(err.error || 'Could not analyze profile.');
      }
      const answer = (await resp.json()) as Answer<ProfileAnalysis>;
      recordAnswer(answer);
      const name = answer.data.name || screen.title;
      const key = matchKey(screen.app, name);
      if (!forceDemoSession && key) {
        const existing = getMatchMemory(settings, key);
        updateSettings({
          matches: {
            ...settings.matches,
            [key]: {
              name,
              notes: existing?.notes ?? '',
              summary: answer.data.summary,
              hooks: answer.data.hooks.map((h) => h.detail),
            },
          },
        });
      }
      const notes = getMatchMemory(settings, key)?.notes ?? '';
      setPanelState({
        kind: 'profile',
        analysis: answer.data,
        notes,
        footer: footerFor(answer),
        canGoBack: Boolean(lastResult),
      });
    } catch (err) {
      setPanelState({
        kind: 'failed',
        message: err instanceof Error ? err.message : 'Something went wrong.',
        canRetry: true,
        showSettings: false,
      });
    }
  };

  const handleLearn = async (mode: LearnMode) => {
    const screen = currentScreen ?? buildScreenFromScene(scene, messages, screenshot);
    setPanelState({
      kind: 'loading',
      message: mode === 'STYLE' ? 'Learning how you text…' : 'Reading your profile…',
    });
    try {
      const resp = await fetch('/api/learn', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          screen,
          mode,
          model: settings.model,
          forceDemo: forceDemoSession,
        }),
      });
      if (!resp.ok) {
        const err = (await resp.json().catch(() => ({}))) as { error?: string };
        throw new Error(err.error || 'Could not learn from screen.');
      }
      const answer = (await resp.json()) as Answer<AboutMe>;
      recordAnswer(answer);
      const learned = answer.data;
      if (!forceDemoSession) {
        updateSettings({ me: mergeLearnedProfile(settings.me, learned, mode) });
      }
      const lines: string[] = [];
      if (learned.style) lines.push(`How you text: ${learned.style}`);
      if (learned.about) lines.push(`About you: ${learned.about}`);
      if (learned.interests.length) lines.push(`Interests: ${learned.interests.join(', ')}`);
      if (learned.examples.length) {
        lines.push(`Saved ${learned.examples.length} of your messages as examples of your voice.`);
      }
      lines.push(
        forceDemoSession
          ? "Demo: your profile wasn't changed."
          : 'You can edit this anytime in Wingman settings.'
      );
      setPanelState({ kind: 'done', title: 'Updated your profile', body: lines.join('\n\n') });
    } catch (err) {
      setPanelState({
        kind: 'failed',
        message: err instanceof Error ? err.message : 'Something went wrong.',
        canRetry: false,
        showSettings: false,
      });
    }
  };

  const handleAskSubmit = (value: string) => {
    const dialog = askDialog;
    setAskDialog(null);
    if (!dialog) return;
    if (dialog.kind === 'INTENT') {
      const trimmed = value.trim();
      if (!trimmed || !currentScreen) return;
      const nextReq = { ...request, intent: trimmed };
      runSuggest(currentScreen, messages, nextReq, 'Writing replies about that…', forceDemoSession);
      return;
    }
    const name =
      (panelState?.kind === 'profile' ? panelState.analysis.name : undefined) ||
      lastResult?.matchName ||
      currentScreen?.title ||
      scene.matchName;
    if (forceDemoSession) {
      showToast("Demo: notes aren't saved.");
      return;
    }
    const key = matchKey(currentScreen?.app ?? scene.app, name);
    if (!key) return;
    const existing = getMatchMemory(settings, key) ?? { name, notes: '', summary: '', hooks: [] };
    const trimmed = value.trim();
    updateSettings({
      matches: {
        ...settings.matches,
        [key]: { ...existing, notes: trimmed },
      },
    });
    showToast(trimmed ? `Saved. Wingman will use this in replies to ${name}.` : 'Notes cleared');
    if (panelState?.kind === 'profile') {
      setPanelState({ ...panelState, notes: trimmed });
    } else if (panelState?.kind === 'replies') {
      setPanelState({ ...panelState, hasNotes: Boolean(trimmed) });
    }
  };

  const handleSelectScene = (next: SampleScene) => {
    setScene(next);
    setMessages(next.messages);
    setDraftText('');
    setBubbleSnoozed(false);
  };

  return (
    <div className="min-h-screen bg-[var(--wm-bg)] text-[var(--wm-text)]">
      {/* Top bar */}
      <header className="sticky top-0 z-30 border-b border-[var(--wm-border)] bg-[var(--wm-surface)]/95 backdrop-blur">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-4 py-3">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-[var(--wm-accent)] text-[var(--wm-on-accent)]">
              <SparkleIcon size={16} />
            </div>
            <span className="text-[17px] font-bold">Wingman</span>
          </div>

          <nav className="flex rounded-full bg-[var(--wm-surface2)] p-1">
            <button
              type="button"
              onClick={() => setTab('simulator')}
              className={`rounded-full px-4 py-1.5 text-[13px] font-bold transition ${
                tab === 'simulator'
                  ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                  : 'text-[var(--wm-muted)] hover:text-[var(--wm-text)]'
              }`}
            >
              Try Bubble
            </button>
            <button
              type="button"
              onClick={() => setTab('settings')}
              className={`rounded-full px-4 py-1.5 text-[13px] font-bold transition ${
                tab === 'settings'
                  ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                  : 'text-[var(--wm-muted)] hover:text-[var(--wm-text)]'
              }`}
            >
              Settings
            </button>
          </nav>
        </div>
      </header>

      <main className="px-4 py-6">
        {tab === 'simulator' ? (
          <SimulatorView
            bubbleEnabled={settings.bubbleEnabled}
            bubbleSnoozed={bubbleSnoozed}
            draftText={draftText}
            onDraftChange={setDraftText}
            scene={scene}
            messages={messages}
            screenshot={screenshot}
            onUploadScreenshot={setScreenshot}
            onSelectScene={handleSelectScene}
            onSendMessage={(text) => {
              setMessages((prev) => [...prev, { fromMe: true, text }]);
              setDraftText('');
            }}
            onAddMatchMessage={(text) => {
              setMessages((prev) => [...prev, { fromMe: false, text }]);
            }}
            onBubbleTap={handleBubbleTap}
            onBubbleLongPress={handleBubbleLongPress}
            onUnsnoozeBubble={() => setBubbleSnoozed(false)}
          />
        ) : (
          <SettingsView
            settings={settings}
            onUpdate={updateSettings}
            onUpdateMe={updateMe}
            onOpenDemo={handleOpenDemo}
            onOpenSimulator={() => setTab('simulator')}
            onResetSpend={() => updateSettings({ spendMicros: 0, reads: 0 })}
            onClearMatches={() => {
              updateSettings({ matches: {} });
              showToast('Forgot saved notes about matches.');
            }}
            onResetAll={() => {
              setSettings(DEFAULT_SETTINGS);
              showToast('Wingman was reset');
            }}
          />
        )}
      </main>

      {panelState && (
        <PanelSheet
          state={panelState}
          onClose={() => setPanelState(null)}
          onRefresh={() => {
            const screen = currentScreen ?? buildScreenFromScene(scene, messages, screenshot);
            runSuggest(screen, messages, request, 'Reading the chat…', forceDemoSession);
          }}
          onRetry={() => retryAction?.()}
          onUse={handleUse}
          onCopy={handleCopy}
          onTweak={handleTweak}
          onTone={handleTone}
          onToggleDate={handleToggleDate}
          onToggleThinkHarder={handleToggleThinkHarder}
          onAskIntent={() =>
            setAskDialog({
              kind: 'INTENT',
              title: 'What do you want to say?',
              initialValue: request.intent,
            })
          }
          onClearIntent={() => {
            if (!currentScreen) return;
            const nextReq = { ...request, intent: '' };
            runSuggest(currentScreen, messages, nextReq, 'Writing replies…', forceDemoSession);
          }}
          onAnalyzeProfile={handleAnalyzeProfile}
          onEditNotes={() => {
            const name =
              (panelState.kind === 'profile' ? panelState.analysis.name : undefined) ||
              lastResult?.matchName ||
              currentScreen?.title ||
              scene.matchName;
            const key = matchKey(currentScreen?.app ?? scene.app, name);
            setAskDialog({
              kind: 'NOTES',
              title: `Notes about ${name}`,
              initialValue: getMatchMemory(settings, key)?.notes ?? '',
            });
          }}
          onMenu={() => {
            if (panelState.kind === 'menu') {
              if (beforeMenu) setPanelState(beforeMenu);
              else setPanelState(null);
              return;
            }
            const prev = panelState.kind === 'loading' ? null : panelState;
            setBeforeMenu(prev);
            setPanelState({ kind: 'menu', canGoBack: Boolean(prev) });
          }}
          onBack={() => {
            if (panelState.kind === 'menu') {
              setPanelState(beforeMenu);
            } else if (panelState.kind === 'profile' && lastResult) {
              const name = lastResult.matchName || currentScreen?.title || scene.matchName;
              const hasNotes = Boolean(
                getMatchMemory(settings, matchKey(currentScreen?.app ?? scene.app, name))?.notes
              );
              setPanelState({
                kind: 'replies',
                result: lastResult,
                replies: lastReplies,
                request,
                busyIndex: -1,
                footer: lastFooter,
                matchName: name,
                hasNotes,
              });
            } else {
              setPanelState(null);
            }
          }}
          onLearn={handleLearn}
          onHideBubble={() => {
            setPanelState(null);
            if (forceDemoSession) {
              showToast('Demo: in the dating app, this hides the bubble until you next open the app.');
            } else {
              setBubbleSnoozed(true);
              showToast('Bubble hidden until you switch apps.');
            }
          }}
          onOpenSettings={() => {
            setPanelState(null);
            setTab('settings');
          }}
          onTryDemo={handleOpenDemo}
        />
      )}

      {askDialog && (
        <AskModal
          title={askDialog.title}
          placeholder={
            askDialog.kind === 'INTENT'
              ? "e.g. say I'm free Saturday, or ask about their trip"
              : 'e.g. has a dog called Bruno, we joked about Goa'
          }
          actionLabel={askDialog.kind === 'INTENT' ? 'Get replies' : 'Save'}
          multiline={askDialog.kind === 'NOTES'}
          initialValue={askDialog.initialValue}
          onSubmit={handleAskSubmit}
          onCancel={() => setAskDialog(null)}
        />
      )}

      {toast && (
        <div className="fixed bottom-5 left-1/2 z-[70] -translate-x-1/2 rounded-full bg-[#1B1A22] px-4 py-2.5 text-[13px] font-medium text-white shadow-lg">
          {toast}
        </div>
      )}
    </div>
  );
};

export default App;
