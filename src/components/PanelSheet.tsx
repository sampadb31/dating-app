import React, { useState } from 'react';
import {
  TONES,
  TWEAKS,
  type LearnMode,
  type ProfileAnalysis,
  type Reply,
  type Suggestions,
  type SuggestRequest,
  type ToneId,
  type TweakId,
} from '../types.ts';
import { CloseIcon, MoreIcon, RefreshIcon, SparkleIcon } from './Icons.tsx';

export type PanelState =
  | { kind: 'loading'; message: string }
  | { kind: 'failed'; message: string; canRetry: boolean; showSettings: boolean }
  | {
      kind: 'replies';
      result: Suggestions;
      replies: Reply[];
      request: SuggestRequest;
      busyIndex: number;
      footer: string;
      matchName: string;
      hasNotes: boolean;
    }
  | {
      kind: 'profile';
      analysis: ProfileAnalysis;
      notes: string;
      footer: string;
      canGoBack: boolean;
    }
  | { kind: 'menu'; canGoBack: boolean }
  | { kind: 'done'; title: string; body: string };

interface PanelSheetProps {
  state: PanelState;
  onClose: () => void;
  onRefresh: () => void;
  onRetry: () => void;
  onUse: (text: string) => void;
  onCopy: (text: string) => void;
  onTweak: (index: number, tweak: TweakId) => void;
  onTone: (tone: ToneId) => void;
  onToggleDate: () => void;
  onToggleThinkHarder: () => void;
  onAskIntent: () => void;
  onClearIntent: () => void;
  onAnalyzeProfile: () => void;
  onEditNotes: () => void;
  onMenu: () => void;
  onBack: () => void;
  onLearn: (mode: LearnMode) => void;
  onHideBubble: () => void;
  onOpenSettings: () => void;
  onTryDemo: () => void;
}

export const PanelSheet: React.FC<PanelSheetProps> = ({
  state,
  onClose,
  onRefresh,
  onRetry,
  onUse,
  onCopy,
  onTweak,
  onTone,
  onToggleDate,
  onToggleThinkHarder,
  onAskIntent,
  onClearIntent,
  onAnalyzeProfile,
  onEditNotes,
  onMenu,
  onBack,
  onLearn,
  onHideBubble,
  onOpenSettings,
  onTryDemo,
}) => {
  const [tweakOpen, setTweakOpen] = useState<number>(-1);
  const [readOpen, setReadOpen] = useState<boolean>(false);

  const headerTitle =
    state.kind === 'replies' && state.matchName
      ? `Wingman · ${state.matchName}`
      : state.kind === 'profile'
        ? state.analysis.name
          ? `Wingman · ${state.analysis.name}`
          : 'Wingman · profile'
        : 'Wingman';

  const interestMeta = (interest: string) => {
    switch (interest) {
      case 'high':
        return { label: 'Interest: high', color: 'var(--wm-good)' };
      case 'medium':
        return { label: 'Interest: medium', color: 'var(--wm-accent)' };
      case 'low':
        return { label: 'Interest: low', color: 'var(--wm-warn-text)' };
      default:
        return { label: 'Interest: unclear', color: 'var(--wm-muted)' };
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-[var(--wm-scrim)] p-0 sm:p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Wingman reply panel"
    >
      <div
        className="animate-sheet flex max-h-[84vh] w-full max-w-[460px] flex-col overflow-hidden rounded-t-[22px] bg-[var(--wm-surface)] text-[var(--wm-text)] shadow-2xl sm:rounded-[22px]"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header bar */}
        <div className="flex items-center gap-2 border-b border-[var(--wm-border)] px-3.5 py-2.5">
          <SparkleIcon size={22} className="shrink-0 text-[var(--wm-accent)]" />
          <div className="min-w-0 flex-1 truncate text-[17px] font-bold">{headerTitle}</div>
          <button
            type="button"
            onClick={onRefresh}
            aria-label="Read the screen again"
            title="Read the screen again"
            className="flex h-10 w-10 items-center justify-center rounded-full text-[var(--wm-muted)] transition hover:bg-[var(--wm-surface2)]"
          >
            <RefreshIcon size={18} />
          </button>
          <button
            type="button"
            onClick={onMenu}
            aria-label="More options"
            title="More options"
            className="flex h-10 w-10 items-center justify-center rounded-full text-[var(--wm-muted)] transition hover:bg-[var(--wm-surface2)]"
          >
            <MoreIcon size={20} />
          </button>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            title="Close"
            className="flex h-10 w-10 items-center justify-center rounded-full text-[var(--wm-muted)] transition hover:bg-[var(--wm-surface2)]"
          >
            <CloseIcon size={18} />
          </button>
        </div>

        {/* Scrollable body */}
        <div className="flex-1 overflow-y-auto px-4 pb-7 pt-3">
          {state.kind === 'loading' && (
            <div className="flex flex-col items-center py-12 text-center">
              <div className="h-10 w-10 animate-spin rounded-full border-4 border-[var(--wm-accent-soft)] border-t-[var(--wm-accent)]" />
              <p className="mt-4 text-[15px] text-[var(--wm-muted)]">{state.message}</p>
              <p className="mt-1.5 text-[13px] text-[var(--wm-muted)]">This usually takes a few seconds.</p>
              <button
                type="button"
                onClick={onClose}
                className="mt-6 rounded-full border border-[var(--wm-border)] px-5 py-2 text-[14px] font-bold text-[var(--wm-text)] transition hover:bg-[var(--wm-surface2)]"
              >
                Cancel
              </button>
            </div>
          )}

          {state.kind === 'failed' && (
            <div className="space-y-4 pt-2">
              <div className="rounded-2xl bg-[var(--wm-warn-bg)] p-4 text-[15px] text-[var(--wm-warn-text)]">
                {state.message}
              </div>
              <div className="flex flex-wrap gap-2">
                {state.canRetry && (
                  <button
                    type="button"
                    onClick={onRetry}
                    className="rounded-full bg-[var(--wm-accent)] px-4 py-2.5 text-[14px] font-bold text-[var(--wm-on-accent)]"
                  >
                    Try again
                  </button>
                )}
                <button
                  type="button"
                  onClick={onTryDemo}
                  className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2.5 text-[14px] font-bold text-[var(--wm-text)]"
                >
                  Try the demo
                </button>
                {state.showSettings && (
                  <button
                    type="button"
                    onClick={onOpenSettings}
                    className="rounded-full border border-[var(--wm-border)] px-4 py-2.5 text-[14px] font-bold text-[var(--wm-text)]"
                  >
                    Settings
                  </button>
                )}
                <button
                  type="button"
                  onClick={onClose}
                  className="rounded-full border border-[var(--wm-border)] px-4 py-2.5 text-[14px] font-bold text-[var(--wm-text)]"
                >
                  Close
                </button>
              </div>
            </div>
          )}

          {state.kind === 'replies' && (
            <div className="space-y-4">
              {state.result.pageType === 'chat' &&
                (state.result.read.summary || state.result.read.tip) && (
                  <div className="rounded-2xl bg-[var(--wm-surface2)] p-3.5">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <span
                        className="rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface)] px-2.5 py-1 text-[12px] font-bold"
                        style={{ color: interestMeta(state.result.read.interest).color }}
                      >
                        {interestMeta(state.result.read.interest).label}
                      </span>
                      {state.result.read.vibe && (
                        <span className="text-[13px] text-[var(--wm-muted)]">{state.result.read.vibe}</span>
                      )}
                    </div>
                    {state.result.read.summary && (
                      <p className="mt-2.5 text-[14px] leading-snug">{state.result.read.summary}</p>
                    )}
                    {state.result.read.tip && (
                      <p className="mt-2 text-[14px] font-bold text-[var(--wm-accent)]">
                        Tip: {state.result.read.tip}
                      </p>
                    )}
                  </div>
                )}

              {state.result.caution && (
                <div className="rounded-2xl bg-[var(--wm-warn-bg)] p-3.5 text-[14px] text-[var(--wm-warn-text)]">
                  {state.result.caution}
                </div>
              )}

              <div>
                <h3 className="text-[17px] font-bold">
                  {state.result.pageType === 'profile' ? 'Openers' : 'Replies'}
                </h3>

                {state.request.intent && (
                  <button
                    type="button"
                    onClick={onClearIntent}
                    className="mt-2 inline-flex items-center gap-1.5 rounded-full bg-[var(--wm-accent)] px-3.5 py-1.5 text-[13px] font-medium text-[var(--wm-on-accent)]"
                  >
                    <span>About: “{state.request.intent}”</span>
                    <span aria-hidden="true">×</span>
                  </button>
                )}

                <div className="mt-2.5 space-y-2.5">
                  {state.replies.map((reply, index) => {
                    const isBusy = state.busyIndex === index;
                    const controlsEnabled = state.busyIndex < 0;
                    const showingTweaks = tweakOpen === index && controlsEnabled;
                    return (
                      <div key={`${index}-${reply.label}`} className="rounded-2xl bg-[var(--wm-surface2)] p-3.5">
                        {reply.label && (
                          <div className="text-[11px] font-bold uppercase tracking-wide text-[var(--wm-accent)]">
                            {reply.label}
                          </div>
                        )}
                        <p className="mt-1 text-[16px] leading-snug">{reply.text}</p>
                        {reply.why && (
                          <p className="mt-1.5 text-[13px] leading-snug text-[var(--wm-muted)]">{reply.why}</p>
                        )}

                        {isBusy ? (
                          <div className="mt-3 flex items-center gap-2 text-[13px] text-[var(--wm-muted)]">
                            <span className="h-4 w-4 animate-spin rounded-full border-2 border-[var(--wm-accent-soft)] border-t-[var(--wm-accent)]" />
                            <span>Rewriting…</span>
                          </div>
                        ) : (
                          <>
                            <div className="mt-3 flex flex-wrap gap-2">
                              <button
                                type="button"
                                onClick={() => onUse(reply.text)}
                                className="rounded-full bg-[var(--wm-accent)] px-4 py-2 text-[14px] font-bold text-[var(--wm-on-accent)] transition hover:opacity-90"
                              >
                                Use
                              </button>
                              <button
                                type="button"
                                onClick={() => onCopy(reply.text)}
                                className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)] transition hover:opacity-90"
                              >
                                Copy
                              </button>
                              <button
                                type="button"
                                disabled={!controlsEnabled}
                                onClick={() => setTweakOpen(showingTweaks ? -1 : index)}
                                className="rounded-full px-3.5 py-2 text-[14px] font-bold text-[var(--wm-accent)] transition hover:bg-[var(--wm-surface)] disabled:opacity-40"
                              >
                                {showingTweaks ? 'Hide tweaks' : 'Tweak'}
                              </button>
                            </div>
                            {showingTweaks && (
                              <div className="mt-2.5 flex flex-wrap gap-1.5">
                                {TWEAKS.map((t) => (
                                  <button
                                    key={t.id}
                                    type="button"
                                    onClick={() => {
                                      setTweakOpen(-1);
                                      onTweak(index, t.id);
                                    }}
                                    className="rounded-full border border-[var(--wm-border)] bg-[var(--wm-surface)] px-3 py-1.5 text-[13px] font-medium text-[var(--wm-text)] transition hover:border-[var(--wm-accent)]"
                                  >
                                    {t.label}
                                  </button>
                                ))}
                              </div>
                            )}
                          </>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Tone & options */}
              <div className="space-y-2 pt-1">
                <div className="text-[13px] font-medium text-[var(--wm-muted)]">Tone</div>
                <div className="flex flex-wrap gap-2">
                  {TONES.map((tone) => {
                    const active = state.request.tone === tone.id;
                    return (
                      <button
                        key={tone.id}
                        type="button"
                        onClick={() => onTone(tone.id)}
                        className={`rounded-full px-3.5 py-2 text-[13px] font-medium transition ${
                          active
                            ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                            : 'bg-[var(--wm-surface2)] text-[var(--wm-text)] hover:opacity-90'
                        }`}
                      >
                        {tone.label}
                      </button>
                    );
                  })}
                </div>
                <div className="flex flex-wrap gap-2 pt-0.5">
                  <button
                    type="button"
                    onClick={onToggleDate}
                    className={`rounded-full px-3.5 py-2 text-[13px] font-medium transition ${
                      state.request.towardDate
                        ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                        : 'bg-[var(--wm-surface2)] text-[var(--wm-text)]'
                    }`}
                  >
                    Steer toward a date
                  </button>
                  <button
                    type="button"
                    onClick={onToggleThinkHarder}
                    className={`rounded-full px-3.5 py-2 text-[13px] font-medium transition ${
                      state.request.thinkHarder
                        ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                        : 'bg-[var(--wm-surface2)] text-[var(--wm-text)]'
                    }`}
                  >
                    Think harder
                  </button>
                </div>
                <div className="pt-1">
                  <button
                    type="button"
                    onClick={onAskIntent}
                    className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
                  >
                    Say something specific…
                  </button>
                </div>
              </div>

              {/* Their profile */}
              <div className="space-y-2 pt-1">
                <div className="text-[13px] font-medium text-[var(--wm-muted)]">Their profile</div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={onAnalyzeProfile}
                    className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)] transition hover:bg-[var(--wm-surface2)]"
                  >
                    Analyze {state.matchName || 'this match'}&apos;s profile
                  </button>
                  <button
                    type="button"
                    onClick={onEditNotes}
                    className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)] transition hover:bg-[var(--wm-surface2)]"
                  >
                    {state.hasNotes ? `Notes about ${state.matchName || 'this match'}` : 'Add notes'}
                  </button>
                </div>
              </div>

              {/* What Wingman read */}
              {state.result.conversation.length > 0 && (
                <div className="pt-1">
                  <button
                    type="button"
                    onClick={() => setReadOpen((v) => !v)}
                    className="py-1 text-[14px] font-bold text-[var(--wm-accent)]"
                  >
                    {readOpen ? 'Hide what Wingman read' : 'What Wingman read'}
                  </button>
                  {readOpen && (
                    <div className="mt-1.5 space-y-1.5 rounded-2xl bg-[var(--wm-surface2)] p-3.5 text-[14px]">
                      {state.result.conversation.map((line, i) => (
                        <p key={i} className={line.fromMe ? 'text-[var(--wm-text)]' : 'text-[var(--wm-muted)]'}>
                          <span className="font-semibold">{line.fromMe ? 'You' : state.matchName || 'Them'}:</span>{' '}
                          {line.text}
                        </p>
                      ))}
                      <p className="pt-1.5 text-[12px] text-[var(--wm-muted)]">
                        Mixed up who said what? Scroll so the latest messages are on screen and tap ↻ at the top.
                      </p>
                    </div>
                  )}
                </div>
              )}

              {state.footer && (
                <p className="pt-2 text-center text-[12px] text-[var(--wm-muted)]">{state.footer}</p>
              )}
            </div>
          )}

          {state.kind === 'profile' && (
            <div className="space-y-4">
              <div>
                <h3 className="text-[18px] font-bold">
                  {[state.analysis.name, state.analysis.age].filter(Boolean).join(', ') || 'Their profile'}
                </h3>
                {state.analysis.vibe && (
                  <p className="mt-0.5 text-[13px] text-[var(--wm-muted)]">{state.analysis.vibe}</p>
                )}
                {state.analysis.summary && (
                  <p className="mt-2 text-[15px] leading-snug">{state.analysis.summary}</p>
                )}
                {state.analysis.interests.length > 0 && (
                  <div className="mt-3 flex flex-wrap gap-1.5">
                    {state.analysis.interests.map((tag) => (
                      <span
                        key={tag}
                        className="rounded-full bg-[var(--wm-surface2)] px-3 py-1 text-[13px] text-[var(--wm-text)]"
                      >
                        {tag}
                      </span>
                    ))}
                  </div>
                )}
              </div>

              {state.analysis.hooks.length > 0 && (
                <div className="space-y-2">
                  <h4 className="text-[16px] font-bold">Things to bring up</h4>
                  {state.analysis.hooks.map((h, i) => (
                    <div key={i} className="rounded-2xl bg-[var(--wm-surface2)] p-3.5">
                      <div className="text-[15px] font-bold">{h.detail}</div>
                      {h.angle && <p className="mt-1 text-[14px] text-[var(--wm-muted)]">{h.angle}</p>}
                    </div>
                  ))}
                </div>
              )}

              {state.analysis.commonGround.length > 0 && (
                <div>
                  <h4 className="text-[16px] font-bold">In common</h4>
                  <ul className="mt-1.5 space-y-1 text-[15px]">
                    {state.analysis.commonGround.map((item, i) => (
                      <li key={i}>• {item}</li>
                    ))}
                  </ul>
                </div>
              )}

              {state.analysis.avoid.length > 0 && (
                <div>
                  <h4 className="text-[16px] font-bold">Probably skip</h4>
                  <ul className="mt-1.5 space-y-1 text-[15px] text-[var(--wm-muted)]">
                    {state.analysis.avoid.map((item, i) => (
                      <li key={i}>• {item}</li>
                    ))}
                  </ul>
                </div>
              )}

              {state.analysis.openers.length > 0 && (
                <div className="space-y-2.5">
                  <h4 className="text-[16px] font-bold">Openers</h4>
                  {state.analysis.openers.map((opener, i) => (
                    <div key={i} className="rounded-2xl bg-[var(--wm-surface2)] p-3.5">
                      <p className="text-[16px] leading-snug">{opener.text}</p>
                      {opener.why && <p className="mt-1 text-[13px] text-[var(--wm-muted)]">{opener.why}</p>}
                      <div className="mt-3 flex flex-wrap gap-2">
                        <button
                          type="button"
                          onClick={() => onUse(opener.text)}
                          className="rounded-full bg-[var(--wm-accent)] px-4 py-2 text-[14px] font-bold text-[var(--wm-on-accent)]"
                        >
                          Use
                        </button>
                        <button
                          type="button"
                          onClick={() => onCopy(opener.text)}
                          className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
                        >
                          Copy
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              {state.notes && (
                <div>
                  <div className="text-[13px] font-medium text-[var(--wm-muted)]">Your notes</div>
                  <p className="mt-1 text-[14px]">{state.notes}</p>
                </div>
              )}

              <div className="flex flex-wrap gap-2 pt-1">
                <button
                  type="button"
                  onClick={onEditNotes}
                  className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
                >
                  {state.notes ? 'Edit notes' : 'Add notes'}
                </button>
                {state.canGoBack && (
                  <button
                    type="button"
                    onClick={onBack}
                    className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
                  >
                    Back to replies
                  </button>
                )}
              </div>

              <p className="text-[13px] text-[var(--wm-muted)]">
                Saved for later: Wingman uses this when it writes replies to {state.analysis.name || 'this match'}.
              </p>
              {state.footer && (
                <p className="pt-1 text-center text-[12px] text-[var(--wm-muted)]">{state.footer}</p>
              )}
            </div>
          )}

          {state.kind === 'menu' && (
            <div className="space-y-2.5 pt-1">
              {[
                { label: 'Reply ideas for this screen', action: onRefresh },
                { label: 'Analyze their profile', action: onAnalyzeProfile },
                { label: 'Learn my texting style from this chat', action: () => onLearn('STYLE') },
                { label: 'Read my own profile', action: () => onLearn('PROFILE') },
                { label: 'Hide the bubble until I leave this app', action: onHideBubble },
                { label: 'Wingman settings', action: onOpenSettings },
              ].map((item) => (
                <button
                  key={item.label}
                  type="button"
                  onClick={item.action}
                  className="flex w-full items-center rounded-2xl border border-[var(--wm-border)] px-4 py-3 text-left text-[14px] font-bold text-[var(--wm-text)] transition hover:bg-[var(--wm-surface2)]"
                >
                  {item.label}
                </button>
              ))}
              {state.canGoBack && (
                <button
                  type="button"
                  onClick={onBack}
                  className="px-3 py-2 text-[14px] font-bold text-[var(--wm-accent)]"
                >
                  Back
                </button>
              )}
              <p className="pt-2 text-[13px] text-[var(--wm-muted)]">
                Wingman never sends anything. Use puts a reply in the message box; you press Send.
              </p>
            </div>
          )}

          {state.kind === 'done' && (
            <div className="space-y-3 pt-2">
              <h3 className="text-[18px] font-bold">{state.title}</h3>
              <p className="whitespace-pre-line text-[15px] leading-relaxed">{state.body}</p>
              <div className="pt-2">
                <button
                  type="button"
                  onClick={onClose}
                  className="rounded-full bg-[var(--wm-accent)] px-5 py-2.5 text-[14px] font-bold text-[var(--wm-on-accent)]"
                >
                  Done
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

interface AskModalProps {
  title: string;
  placeholder: string;
  actionLabel: string;
  multiline: boolean;
  initialValue: string;
  onSubmit: (value: string) => void;
  onCancel: () => void;
}

export const AskModal: React.FC<AskModalProps> = ({
  title,
  placeholder,
  actionLabel,
  multiline,
  initialValue,
  onSubmit,
  onCancel,
}) => {
  const [value, setValue] = useState(initialValue);

  return (
    <div
      className="fixed inset-0 z-[60] flex items-center justify-center bg-[var(--wm-scrim)] p-4"
      onClick={onCancel}
    >
      <div
        className="w-full max-w-[400px] rounded-2xl border border-[var(--wm-border)] bg-[var(--wm-surface)] p-5 text-[var(--wm-text)] shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h3 className="text-[17px] font-bold">{title}</h3>
        <div className="mt-3">
          {multiline ? (
            <textarea
              rows={4}
              autoFocus
              value={value}
              onChange={(e) => setValue(e.target.value)}
              placeholder={placeholder}
              className="w-full rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2.5 text-[15px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
            />
          ) : (
            <input
              type="text"
              autoFocus
              value={value}
              onChange={(e) => setValue(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') onSubmit(value);
              }}
              placeholder={placeholder}
              className="w-full rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2.5 text-[15px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
            />
          )}
        </div>
        <div className="mt-4 flex justify-end gap-2">
          <button
            type="button"
            onClick={onCancel}
            className="rounded-full px-4 py-2 text-[14px] font-bold text-[var(--wm-muted)] hover:bg-[var(--wm-surface2)]"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => onSubmit(value)}
            className="rounded-full bg-[var(--wm-accent)] px-5 py-2 text-[14px] font-bold text-[var(--wm-on-accent)]"
          >
            {actionLabel}
          </button>
        </div>
      </div>
    </div>
  );
};
