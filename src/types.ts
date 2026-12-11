export type DatingAppId = 'bumble' | 'tinder' | 'hinge';

export interface DatingAppMeta {
  id: DatingAppId;
  label: string;
  packageName: string;
}

export const DATING_APPS: DatingAppMeta[] = [
  { id: 'bumble', label: 'Bumble', packageName: 'com.bumble.app' },
  { id: 'tinder', label: 'Tinder', packageName: 'com.tinder' },
  { id: 'hinge', label: 'Hinge', packageName: 'co.hinge.app' },
];

export type GeminiModelId = 'gemini-4-hydrogen' | 'gemini-3.5-flash-lite';

export interface GeminiModelMeta {
  id: GeminiModelId;
  label: string;
  estimate: string;
  inputPerMillion: number;
  outputPerMillion: number;
}

export const GEMINI_MODELS: GeminiModelMeta[] = [
  {
    id: 'gemini-4-hydrogen',
    label: 'Gemini 4 Flash (recommended)',
    estimate: 'best balance of wit, speed & screenshot reading',
    inputPerMillion: 0.3,
    outputPerMillion: 2.5,
  },
  {
    id: 'gemini-3.5-flash-lite',
    label: 'Gemini 3.5 Flash Lite (fastest)',
    estimate: 'ultra-fast & lowest token cost',
    inputPerMillion: 0.1,
    outputPerMillion: 0.4,
  },
];

export const DEFAULT_GEMINI_MODEL: GeminiModelId = 'gemini-4-hydrogen';

export function normalizeGeminiModel(model: string | undefined): GeminiModelId {
  if (model === 'gemini-4-hydrogen' || model === 'gemini-3.5-flash-lite') {
    return model;
  }
  return DEFAULT_GEMINI_MODEL;
}

export type ToneId = 'BALANCED' | 'PLAYFUL' | 'FLIRTY' | 'CHILL';

export const TONES: { id: ToneId; label: string; hint: string }[] = [
  { id: 'BALANCED', label: 'Balanced', hint: 'a mix of approaches: one playful, one curious, one sincere, and so on' },
  { id: 'PLAYFUL', label: 'Playful', hint: 'light, funny and teasing' },
  { id: 'FLIRTY', label: 'Flirty', hint: 'confident and flirty, but tasteful' },
  { id: 'CHILL', label: 'Chill', hint: 'relaxed and low-effort, short texts' },
];

export type TweakId = 'SHORTER' | 'FUNNIER' | 'BOLDER' | 'SOFTER' | 'DIFFERENT';

export const TWEAKS: { id: TweakId; label: string; instruction: string }[] = [
  { id: 'SHORTER', label: 'Shorter', instruction: 'Make it shorter and punchier.' },
  { id: 'FUNNIER', label: 'Funnier', instruction: 'Make it funnier.' },
  { id: 'BOLDER', label: 'Bolder', instruction: 'Make it a bit bolder and more confident.' },
  { id: 'SOFTER', label: 'Softer', instruction: 'Make it softer and warmer.' },
  { id: 'DIFFERENT', label: 'New angle', instruction: 'Write a fresh alternative with a different angle.' },
];

export type LearnMode = 'PROFILE' | 'STYLE';

export interface UserProfile {
  about: string;
  style: string;
  examples: string;
}

export interface MatchMemory {
  name: string;
  notes: string;
  summary: string;
  hooks: string[];
}

export interface SuggestRequest {
  count: number;
  tone: ToneId;
  towardDate: boolean;
  intent: string;
  thinkHarder: boolean;
}

export interface ChatLine {
  fromMe: boolean;
  text: string;
}

export interface ChatRead {
  interest: 'high' | 'medium' | 'low' | 'unclear';
  vibe: string;
  summary: string;
  tip: string;
}

export interface Reply {
  label: string;
  text: string;
  why: string;
}

export interface Suggestions {
  pageType: 'chat' | 'profile' | 'other';
  matchName: string;
  conversation: ChatLine[];
  stage: 'opener' | 'your_turn' | 'waiting_on_match' | 'stalled';
  read: ChatRead;
  replies: Reply[];
  caution: string;
}

export interface Hook {
  detail: string;
  source: string;
  angle: string;
}

export interface Opener {
  text: string;
  why: string;
}

export interface ProfileAnalysis {
  name: string;
  age: string;
  summary: string;
  vibe: string;
  interests: string[];
  hooks: Hook[];
  commonGround: string[];
  avoid: string[];
  openers: Opener[];
}

export interface AboutMe {
  about: string;
  interests: string[];
  style: string;
  examples: string[];
}

export interface CapturedScreen {
  app: DatingAppId;
  title: string;
  text: string;
  pageTypeHint?: 'chat' | 'profile';
  screenshotBase64?: string | null;
  screenshotMimeType?: string | null;
}

export interface Answer<T> {
  data: T;
  model: string;
  cost: number;
  isDemo: boolean;
}

export interface WingmanSettings {
  model: GeminiModelId;
  replyCount: number;
  tone: ToneId;
  towardDate: boolean;
  thinkHarder: boolean;
  bubbleEnabled: boolean;
  darkMode: boolean;
  me: UserProfile;
  spendMicros: number;
  reads: number;
  matches: Record<string, MatchMemory>;
}

export function matchKey(app: DatingAppId | undefined, name: string | undefined): string | null {
  const clean = (name ?? '').trim().toLowerCase();
  if (!clean) return null;
  return `${app ?? 'other'}:${clean}`;
}

export function formatCost(usd: number): string {
  if (usd <= 0) return 'free';
  if (usd < 0.01) return 'under 1¢';
  if (usd < 1) return `≈ ${(usd * 100).toFixed(1).replace(/\.0$/, '')}¢`;
  return `≈ $${usd.toFixed(2)}`;
}
