import React, { useRef, useState } from 'react';
import { SAMPLE_SCENES, type SampleScene } from '../demoData.ts';
import type { CapturedScreen, ChatLine, DatingAppId } from '../types.ts';
import { SparkleIcon } from './Icons.tsx';

export interface UploadedScreenshot {
  dataUrl: string;
  base64: string;
  mimeType: string;
  name: string;
}

interface SimulatorViewProps {
  bubbleEnabled: boolean;
  bubbleSnoozed: boolean;
  draftText: string;
  onDraftChange: (text: string) => void;
  scene: SampleScene;
  messages: ChatLine[];
  screenshot: UploadedScreenshot | null;
  onUploadScreenshot: (shot: UploadedScreenshot | null) => void;
  onSelectScene: (scene: SampleScene) => void;
  onSendMessage: (text: string) => void;
  onAddMatchMessage: (text: string) => void;
  onBubbleTap: (screen: CapturedScreen, conversation: ChatLine[]) => void;
  onBubbleLongPress: () => void;
  onUnsnoozeBubble: () => void;
}

const APP_ACCENT: Record<DatingAppId, { bg: string; label: string }> = {
  bumble: { bg: '#FFC629', label: 'Bumble' },
  tinder: { bg: '#FE3C72', label: 'Tinder' },
  hinge: { bg: '#2B2B30', label: 'Hinge' },
};

export function buildScreenFromScene(
  scene: SampleScene,
  messages: ChatLine[],
  screenshot?: UploadedScreenshot | null
): CapturedScreen {
  if (screenshot) {
    return {
      app: scene.app,
      title: '',
      text: 'The user uploaded a real dating app screenshot. Read the screenshot directly to identify the match, page type, and conversation or profile.',
      screenshotBase64: screenshot.base64,
      screenshotMimeType: screenshot.mimeType,
    };
  }

  const lines: string[] = [
    `Match: ${scene.matchName}, ${scene.matchAge}`,
    `Bio: ${scene.matchBio}`,
    ...scene.matchPrompts.map((p) => `Prompt: ${p.prompt} — ${p.answer}`),
  ];
  if (messages.length > 0) {
    lines.push('Messages:');
    for (const msg of messages) {
      lines.push(`${msg.fromMe ? 'R (You)' : `L (${scene.matchName})`}: ${msg.text}`);
    }
  }
  return {
    app: scene.app,
    title: scene.matchName,
    text: lines.join('\n'),
    pageTypeHint: scene.pageType,
  };
}

export const SimulatorView: React.FC<SimulatorViewProps> = ({
  bubbleEnabled,
  bubbleSnoozed,
  draftText,
  onDraftChange,
  scene,
  messages,
  screenshot,
  onUploadScreenshot,
  onSelectScene,
  onSendMessage,
  onAddMatchMessage,
  onBubbleTap,
  onBubbleLongPress,
  onUnsnoozeBubble,
}) => {
  const frameRef = useRef<HTMLDivElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [bubbleSide, setBubbleSide] = useState<'left' | 'right'>('right');
  const [bubbleY, setBubbleY] = useState<number>(220);
  const [dragPos, setDragPos] = useState<{ x: number; y: number } | null>(null);
  const [simMatchInput, setSimMatchInput] = useState('');

  const pressState = useRef<{
    startX: number;
    startY: number;
    originX: number;
    originY: number;
    dragging: boolean;
    longPressed: boolean;
    timer: number | null;
  } | null>(null);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) return;
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = typeof reader.result === 'string' ? reader.result : '';
      const commaIdx = dataUrl.indexOf(',');
      if (commaIdx === -1) return;
      onUploadScreenshot({
        dataUrl,
        base64: dataUrl.slice(commaIdx + 1),
        mimeType: file.type,
        name: file.name,
      });
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLButtonElement>) => {
    const frame = frameRef.current;
    if (!frame) return;
    const rect = frame.getBoundingClientRect();
    const originX = bubbleSide === 'left' ? 12 : rect.width - 72;
    const originY = bubbleY;
    e.currentTarget.setPointerCapture(e.pointerId);

    const timer = window.setTimeout(() => {
      if (pressState.current && !pressState.current.dragging) {
        pressState.current.longPressed = true;
        onBubbleLongPress();
      }
    }, 520);

    pressState.current = {
      startX: e.clientX,
      startY: e.clientY,
      originX,
      originY,
      dragging: false,
      longPressed: false,
      timer,
    };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLButtonElement>) => {
    const st = pressState.current;
    const frame = frameRef.current;
    if (!st || !frame) return;
    const dx = e.clientX - st.startX;
    const dy = e.clientY - st.startY;
    if (!st.dragging && !st.longPressed && Math.hypot(dx, dy) > 8) {
      st.dragging = true;
      if (st.timer) window.clearTimeout(st.timer);
    }
    if (st.dragging) {
      const rect = frame.getBoundingClientRect();
      const nx = Math.max(8, Math.min(rect.width - 68, st.originX + dx));
      const ny = Math.max(64, Math.min(rect.height - 130, st.originY + dy));
      setDragPos({ x: nx, y: ny });
    }
  };

  const handlePointerUp = () => {
    const st = pressState.current;
    const frame = frameRef.current;
    if (!st) return;
    if (st.timer) window.clearTimeout(st.timer);

    if (st.dragging && dragPos && frame) {
      const rect = frame.getBoundingClientRect();
      setBubbleSide(dragPos.x + 30 < rect.width / 2 ? 'left' : 'right');
      setBubbleY(dragPos.y);
      setDragPos(null);
    } else if (!st.longPressed) {
      onBubbleTap(buildScreenFromScene(scene, messages, screenshot), screenshot ? [] : messages);
    }
    pressState.current = null;
  };

  const appStyle = APP_ACCENT[scene.app];

  return (
    <div className="mx-auto grid max-w-5xl grid-cols-1 gap-6 lg:grid-cols-[1fr_390px]">
      {/* Left column: scene picker, screenshot upload & controls */}
      <div className="space-y-4">
        <div className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
          <h2 className="text-[17px] font-bold">Interactive dating app preview</h2>
          <p className="mt-1 text-[13px] text-[var(--wm-muted)]">
            Tap the purple floating bubble on the phone to have Gemini read the screen and open Wingman&apos;s reply panel.
            Hold (or right-click) the bubble for the menu, or drag it to either edge.
          </p>

          <div className="mt-3 flex flex-wrap gap-2">
            {SAMPLE_SCENES.map((item) => {
              const selected = !screenshot && item.id === scene.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    onUploadScreenshot(null);
                    onSelectScene(item);
                  }}
                  className={`rounded-full px-3.5 py-2 text-[13px] font-semibold transition ${
                    selected
                      ? 'bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                      : 'bg-[var(--wm-surface2)] text-[var(--wm-text)] hover:opacity-90'
                  }`}
                >
                  {item.label}
                </button>
              );
            })}
          </div>
        </div>

        {/* Upload a real screenshot for Gemini Vision */}
        <div className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
          <h3 className="text-[15px] font-bold">Read a real screenshot with Gemini</h3>
          <p className="mt-1 text-[13px] text-[var(--wm-muted)]">
            Upload a Bumble, Tinder, or Hinge chat or profile screenshot, then tap the purple bubble for tailored replies.
          </p>
          <input
            ref={fileInputRef}
            type="file"
            accept="image/png,image/jpeg,image/webp"
            onChange={handleFileChange}
            className="hidden"
          />
          <div className="mt-3 flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
            >
              {screenshot ? 'Replace screenshot' : 'Upload screenshot'}
            </button>
            {screenshot && (
              <button
                type="button"
                onClick={() => onUploadScreenshot(null)}
                className="rounded-full border border-[var(--wm-border)] px-4 py-2 text-[14px] font-bold text-[var(--wm-muted)]"
              >
                Clear ({screenshot.name})
              </button>
            )}
          </div>
        </div>

        {!screenshot && scene.pageType === 'chat' && (
          <div className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
            <h3 className="text-[15px] font-bold">Simulate a message from {scene.matchName}</h3>
            <p className="mt-1 text-[13px] text-[var(--wm-muted)]">
              Add a new incoming message to test how Wingman reads the updated thread.
            </p>
            <div className="mt-3 flex gap-2">
              <input
                type="text"
                value={simMatchInput}
                onChange={(e) => setSimMatchInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && simMatchInput.trim()) {
                    onAddMatchMessage(simMatchInput.trim());
                    setSimMatchInput('');
                  }
                }}
                placeholder={`Type what ${scene.matchName} says…`}
                className="min-w-0 flex-1 rounded-xl border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-3 py-2 text-[14px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
              />
              <button
                type="button"
                onClick={() => {
                  if (!simMatchInput.trim()) return;
                  onAddMatchMessage(simMatchInput.trim());
                  setSimMatchInput('');
                }}
                className="rounded-full bg-[var(--wm-accent-soft)] px-4 py-2 text-[14px] font-bold text-[var(--wm-text)]"
              >
                Add
              </button>
            </div>
          </div>
        )}

        <div className="rounded-[18px] border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
          <h3 className="text-[15px] font-bold">How Use works</h3>
          <p className="mt-1 text-[13px] leading-relaxed text-[var(--wm-muted)]">
            Wingman never sends messages automatically. Tapping <strong className="text-[var(--wm-text)]">Use</strong>{' '}
            drops the suggested reply into the message box on the phone so you can edit it and press{' '}
            <strong className="text-[var(--wm-text)]">Send</strong> yourself.
          </p>
          {bubbleSnoozed && (
            <button
              type="button"
              onClick={onUnsnoozeBubble}
              className="mt-3 rounded-full bg-[var(--wm-accent)] px-4 py-2 text-[13px] font-bold text-[var(--wm-on-accent)]"
            >
              Show bubble again
            </button>
          )}
        </div>
      </div>

      {/* Right column: interactive mobile screen with floating bubble */}
      <div
        ref={frameRef}
        className="relative mx-auto flex h-[620px] w-full max-w-[390px] flex-col overflow-hidden rounded-[28px] border-2 border-[var(--wm-border)] bg-[var(--wm-surface)] shadow-xl"
      >
        {screenshot ? (
          <div className="relative flex-1 overflow-y-auto bg-black">
            <img
              src={screenshot.dataUrl}
              alt="Uploaded dating app screenshot"
              className="h-full w-full object-contain"
            />
          </div>
        ) : (
          <>
            {/* Simulated dating app top bar */}
            <div
              className="flex items-center justify-between px-4 py-3"
              style={{
                backgroundColor: appStyle.bg,
                color: scene.app === 'bumble' ? '#1B1A22' : '#FFFFFF',
              }}
            >
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 items-center justify-center rounded-full bg-black/15 text-[15px] font-bold">
                  {scene.matchName[0]}
                </div>
                <div>
                  <div className="text-[15px] font-bold leading-tight">
                    {scene.matchName}, {scene.matchAge}
                  </div>
                  <div className="text-[11px] opacity-80">{appStyle.label}</div>
                </div>
              </div>
              <span className="rounded-full bg-black/15 px-2.5 py-1 text-[11px] font-semibold">
                {scene.pageType === 'chat' ? 'Chat' : 'Profile'}
              </span>
            </div>

            {/* Simulated screen content */}
            <div className="flex-1 space-y-3 overflow-y-auto bg-[var(--wm-bg)] p-3.5">
              {scene.pageType === 'profile' ? (
                <div className="space-y-3">
                  <div className="rounded-2xl border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
                    <div className="text-[12px] font-bold uppercase tracking-wide text-[var(--wm-muted)]">Bio</div>
                    <p className="mt-1 text-[14px] leading-snug">{scene.matchBio}</p>
                    <div className="mt-3 flex flex-wrap gap-1.5">
                      {scene.matchTags.map((tag) => (
                        <span
                          key={tag}
                          className="rounded-full bg-[var(--wm-surface2)] px-2.5 py-1 text-[12px] text-[var(--wm-text)]"
                        >
                          {tag}
                        </span>
                      ))}
                    </div>
                  </div>
                  {scene.matchPrompts.map((item, idx) => (
                    <div key={idx} className="rounded-2xl border border-[var(--wm-border)] bg-[var(--wm-surface)] p-4">
                      <div className="text-[12px] font-semibold text-[var(--wm-muted)]">{item.prompt}</div>
                      <p className="mt-1.5 text-[16px] font-medium leading-snug">{item.answer}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="space-y-2.5">
                  <div className="rounded-xl bg-[var(--wm-surface)] p-2.5 text-center text-[12px] text-[var(--wm-muted)]">
                    Matched with {scene.matchName} · {scene.matchBio}
                  </div>
                  {messages.map((msg, i) => (
                    <div key={i} className={`flex ${msg.fromMe ? 'justify-end' : 'justify-start'}`}>
                      <div
                        className={`max-w-[78%] rounded-2xl px-3.5 py-2 text-[14px] leading-snug ${
                          msg.fromMe
                            ? 'rounded-br-sm bg-[var(--wm-accent)] text-[var(--wm-on-accent)]'
                            : 'rounded-bl-sm border border-[var(--wm-border)] bg-[var(--wm-surface)] text-[var(--wm-text)]'
                        }`}
                      >
                        {msg.text}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </>
        )}

        {/* Message input box (you press Send) */}
        <div className="flex items-center gap-2 border-t border-[var(--wm-border)] bg-[var(--wm-surface)] p-3">
          <input
            type="text"
            value={draftText}
            onChange={(e) => onDraftChange(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && draftText.trim()) {
                onSendMessage(draftText.trim());
              }
            }}
            placeholder={
              screenshot
                ? 'Draft reply…'
                : scene.pageType === 'profile'
                  ? 'Write a comment or opener…'
                  : `Message ${scene.matchName}…`
            }
            className="min-w-0 flex-1 rounded-full border border-[var(--wm-border)] bg-[var(--wm-surface2)] px-4 py-2 text-[14px] text-[var(--wm-text)] placeholder:text-[var(--wm-muted)] focus:border-[var(--wm-accent)] focus:outline-none"
          />
          <button
            type="button"
            disabled={!draftText.trim()}
            onClick={() => {
              if (draftText.trim()) onSendMessage(draftText.trim());
            }}
            className="rounded-full bg-[var(--wm-accent)] px-4 py-2 text-[13px] font-bold text-[var(--wm-on-accent)] transition hover:opacity-90 disabled:opacity-40"
          >
            Send
          </button>
        </div>

        {/* Floating Wingman Bubble */}
        {bubbleEnabled && !bubbleSnoozed && (
          <button
            type="button"
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onContextMenu={(e) => {
              e.preventDefault();
              onBubbleLongPress();
            }}
            aria-label="Wingman: get reply ideas. Hold for more options."
            title="Tap for reply ideas · Hold or right-click for menu · Drag to move"
            style={
              dragPos
                ? { left: dragPos.x, top: dragPos.y, transition: 'none' }
                : {
                    left: bubbleSide === 'left' ? 12 : undefined,
                    right: bubbleSide === 'right' ? 12 : undefined,
                    top: bubbleY,
                    transition: 'left 180ms ease, right 180ms ease, top 180ms ease, transform 90ms ease',
                  }
            }
            className="absolute z-20 flex h-[56px] w-[56px] cursor-grab touch-none items-center justify-center rounded-full border-2 border-white bg-[#5B3FE0] text-white shadow-lg active:scale-90 active:cursor-grabbing"
          >
            <SparkleIcon size={24} />
          </button>
        )}
      </div>
    </div>
  );
};
