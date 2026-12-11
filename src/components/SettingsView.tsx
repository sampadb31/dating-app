import React from 'react';
import {
  formatCost,
  GEMINI_MODELS,
  type GeminiModelId,
  type WingmanSettings,
} from '../types.ts';
import { WingmanBadgeIcon } from './Icons.tsx';

interface SettingsViewProps {
  settings: WingmanSettings;
  onUpdate: (patch: Partial<WingmanSettings>) => void;
  onUpdateMe: (patch: Partial<WingmanSettings['me']>) => void;
  onOpenDemo: () => void;
  onOpenSimulator: () => void;
  onResetSpend: () => void;
  onClearMatches: () => void;
  onResetAll: () => void;
}

export const SettingsView: React.FC<SettingsViewProps> = ({
  settings,
  onUpdate,
  onUpdateMe,
  onOpenDemo,
  onOpenSimulator,
  onResetSpend,
  onClearMatches,
  onResetAll,
}) => {
  const matchCount = Object.keys(settings.matches).length;
  const spendUsd = settings.spendMicros / 1_000_000;

  return (
    <div className="mx-auto max-w-[600px] space-y-4 pb-10">
      {/* Header */}
      <div className="flex items-center gap-3 px-1 pt-1">
        <WingmanBadgeIcon size={52} />
        <div>
          <h1 className="text-[26px] font-bold leading-tight">Wingman</h1>
          <p className="text-[13px] text-[var(--wm-muted)]">
            Reply ideas for Bumble, Tinder and Hinge, powered by Google Gemini. You always press Send.
          </p>
        </div>
      </div>

      {/* 1. About you */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">1. About you (optional)</h2>
        <p className="mt-1 text-[13px] text-[var(--wm-muted)]">
          Real details make better replies. Wingman never makes things up about you, so the more it knows, the more it can use.
        </p>

        <div className="mt-3 space-y-3">
          <div>
            <label className="block text-[13px] font-bold text-[var(--wm-muted)]">About you</label>
            <textarea
              rows={2}
              value={settings.me.about}
              onChange={(e) => onUpdateMe({ about: e.target.value })}
              placeholder="e.g. 27, product designer in Pune. Into treks, filter coffee and stand-up comedy"
              className="mt-1 w-full rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2 text-[15px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-[13px] font-bold text-[var(--wm-muted)]">How you text</label>
            <textarea
              rows={2}
              value={settings.me.style}
              onChange={(e) => onUpdateMe({ style: e.target.value })}
              placeholder="e.g. short and teasing, mostly lowercase, some Hinglish, few emojis"
              className="mt-1 w-full rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2 text-[15px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-[13px] font-bold text-[var(--wm-muted)]">
              Messages you&apos;ve sent (one per line)
            </label>
            <textarea
              rows={3}
              value={settings.me.examples}
              onChange={(e) => onUpdateMe({ examples: e.target.value })}
              placeholder="A few of your own messages, so replies sound like you"
              className="mt-1 w-full rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2 text-[15px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
            />
          </div>
        </div>

        <p className="mt-2.5 text-[13px] text-[var(--wm-muted)]">
          Saved locally as you type. Or hold the bubble and choose Read my own profile or Learn my texting style.
        </p>
      </section>

      {/* 2. How to use it */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">How to use it</h2>
        <ol className="mt-2.5 space-y-1.5 text-[14px] leading-snug">
          <li>1. Open a chat or a profile in Bumble, Tinder or Hinge — or upload a screenshot in Try Bubble.</li>
          <li>2. Tap the purple Wingman bubble. Gemini reads the screen and suggests replies in a few seconds.</li>
          <li>3. Tap Use to put a reply in the message box, change it if you like, and press Send yourself. Or tap Copy.</li>
          <li>4. Not quite right? Pick a tone, tap Tweak for shorter or funnier, or tap Say something specific.</li>
          <li>5. Hold the bubble for more: analyze a whole profile, learn your texting style, or hide the bubble. Drag the bubble to move it.</li>
        </ol>
        <div className="mt-3 flex flex-wrap gap-2">
          <button
            type="button"
            onClick={onOpenSimulator}
            className="rounded-full bg-[var(--wm-accent)] px-4 py-2 text-[14px] font-bold text-[var(--wm-on-accent)]"
          >
            Open interactive bubble
          </button>
          <button
            type="button"
            onClick={onOpenDemo}
            className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
          >
            Try the demo
          </button>
        </div>
        <p className="mt-1.5 text-[13px] text-[var(--wm-muted)]">
          The demo shows a sample chat using bundled sample answers without calling the API.
        </p>
      </section>

      {/* 3. Settings */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">Settings</h2>

        <div className="mt-3">
          <div className="text-[13px] font-bold text-[var(--wm-muted)]">Gemini model</div>
          <div className="mt-2 space-y-2">
            {GEMINI_MODELS.map((m) => (
              <label
                key={m.id}
                className="flex cursor-pointer items-start gap-2.5 rounded-xl p-2 transition hover:bg-[var(--wm-surface2)]"
              >
                <input
                  type="radio"
                  name="gemini-model"
                  checked={settings.model === m.id}
                  onChange={() => onUpdate({ model: m.id as GeminiModelId })}
                  className="mt-1 h-4 w-4 accent-[var(--wm-accent)]"
                />
                <div>
                  <div className="text-[15px] font-medium">{m.label}</div>
                  <div className="text-[13px] text-[var(--wm-muted)]">{m.estimate}</div>
                </div>
              </label>
            ))}
          </div>
          <p className="mt-1 text-[13px] text-[var(--wm-muted)]">Each reply panel shows what that tap cost.</p>
        </div>

        <div className="mt-4">
          <div className="text-[13px] font-bold text-[var(--wm-muted)]">Replies per tap</div>
          <div className="mt-2 flex gap-2">
            {[3, 4, 5].map((n) => (
              <button
                key={n}
                type="button"
                onClick={() => onUpdate({ replyCount: n })}
                className={`rounded-full px-4 py-1.5 text-[13px] font-semibold transition ${
                  settings.replyCount === n
                    ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                    : 'bg-[var(--wm-surface2)] text-[var(--wm-text)]'
                }`}
              >
                {n}
              </button>
            ))}
          </div>
        </div>

        <div className="mt-4 space-y-3 border-t border-[var(--wm-border)] pt-3.5">
          <label className="flex cursor-pointer items-center justify-between gap-3">
            <span className="text-[15px]">Show the bubble in dating apps</span>
            <input
              type="checkbox"
              checked={settings.bubbleEnabled}
              onChange={(e) => onUpdate({ bubbleEnabled: e.target.checked })}
              className="h-5 w-5 accent-[var(--wm-accent)]"
            />
          </label>
          <label className="flex cursor-pointer items-center justify-between gap-3">
            <span className="text-[15px]">Dark theme</span>
            <input
              type="checkbox"
              checked={settings.darkMode}
              onChange={(e) => onUpdate({ darkMode: e.target.checked })}
              className="h-5 w-5 accent-[var(--wm-accent)]"
            />
          </label>
        </div>
      </section>

      {/* 4. Spending */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">Spending</h2>
        <p className="mt-2 text-[15px]">
          {settings.reads === 0
            ? 'Nothing spent yet.'
            : `${formatCost(spendUsd)} so far, over ${settings.reads} ${settings.reads === 1 ? 'request' : 'requests'}.`}
        </p>
        <p className="mt-1.5 text-[13px] text-[var(--wm-muted)]">
          Estimated from Gemini&apos;s token counts.
        </p>
        <div className="mt-3">
          <button
            type="button"
            onClick={onResetSpend}
            className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
          >
            Reset
          </button>
        </div>
      </section>

      {/* 5. Privacy */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">Privacy</h2>
        <ul className="mt-2 space-y-1.5 text-[14px] leading-snug">
          <li>• Wingman reads the screen only when you tap the bubble or one of its buttons.</li>
          <li>• It never reads what you&apos;re typing in the message box.</li>
          <li>• Your profile and notes about matches stay stored locally in your browser.</li>
          <li>• Wingman never taps, scrolls or sends messages. Use fills in the message box; you press Send.</li>
        </ul>
        <p className="mt-3 text-[13px] text-[var(--wm-muted)]">
          {matchCount === 0
            ? 'No saved notes about matches.'
            : matchCount === 1
              ? 'Wingman has notes about 1 match.'
              : `Wingman has notes about ${matchCount} matches.`}
        </p>
        <div className="mt-3 flex flex-wrap gap-2">
          <button
            type="button"
            onClick={onClearMatches}
            className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
          >
            Forget notes about matches
          </button>
          <button
            type="button"
            onClick={onResetAll}
            className="rounded-full px-4 py-2 text-[14px] font-bold text-[var(--wm-accent)] hover:bg-[var(--wm-surface2)]"
          >
            Reset everything
          </button>
        </div>
      </section>

      {/* 6. Install on Android (APK) */}
      <section className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
        <h2 className="text-[17px] font-bold">Install on Android (APK)</h2>
        <p className="mt-1 text-[13px] text-[var(--wm-muted)]">
          The native Android Kotlin app in this workspace is updated to use your Google Gemini API key directly on your phone.
        </p>
        <ol className="mt-2.5 space-y-1.5 text-[14px] leading-snug">
          <li>
            1. Export this project to GitHub (or download the code) — the included{' '}
            <span className="font-semibold">Build Wingman</span> GitHub Action automatically builds{' '}
            <span className="font-mono text-[13px]">app-release.apk</span> under <span className="font-semibold">Actions → Artifacts</span>, or build locally with{' '}
            <span className="font-mono text-[13px]">./gradlew :app:assembleRelease</span>.
          </li>
          <li>2. Transfer the APK to your Android phone, open it, and allow installing unknown apps.</li>
          <li>3. Open Wingman, paste your Google Gemini API key (starts with <span className="font-mono text-[13px]">AIza</span>), and turn on Wingman in Android Accessibility settings.</li>
          <li>4. Open Bumble, Tinder, or Hinge and tap the floating purple bubble.</li>
        </ol>
      </section>

      <p className="px-1 text-[13px] text-[var(--wm-muted)]">
        Wingman 1.0 · powered by Google Gemini · suggestions only. You decide what to send.
      </p>
    </div>
  );
};
