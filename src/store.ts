import {
  DEFAULT_GEMINI_MODEL,
  normalizeGeminiModel,
  type AboutMe,
  type LearnMode,
  type MatchMemory,
  type UserProfile,
  type WingmanSettings,
} from './types.ts';

const STORAGE_KEY = 'wingman_settings_v1';

export const DEFAULT_SETTINGS: WingmanSettings = {
  model: DEFAULT_GEMINI_MODEL,
  replyCount: 4,
  tone: 'BALANCED',
  towardDate: false,
  thinkHarder: false,
  bubbleEnabled: true,
  darkMode: false,
  me: {
    about: '',
    style: '',
    examples: '',
  },
  spendMicros: 0,
  reads: 0,
  matches: {},
};

export function loadSettings(): WingmanSettings {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<WingmanSettings>;
    return {
      ...DEFAULT_SETTINGS,
      ...parsed,
      model: normalizeGeminiModel(parsed.model),
      replyCount: Math.min(5, Math.max(3, Number(parsed.replyCount ?? 4))),
      me: {
        ...DEFAULT_SETTINGS.me,
        ...(parsed.me ?? {}),
      },
      matches: parsed.matches && typeof parsed.matches === 'object' ? parsed.matches : {},
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function saveSettings(settings: WingmanSettings): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // Storage unavailable in restricted iframe contexts.
  }
}

export function mergeLearnedProfile(current: UserProfile, learned: AboutMe, mode: LearnMode): UserProfile {
  const interestsLine = learned.interests.length > 0 ? `Interests: ${learned.interests.join(', ')}` : '';
  const learnedAbout = [learned.about, interestsLine].filter((s) => s.trim().length > 0).join('\n');
  const newAbout =
    !learnedAbout
      ? current.about
      : mode === 'PROFILE' || !current.about.trim()
        ? learnedAbout
        : current.about;

  const existingExamples = current.examples
    .split('\n')
    .map((s) => s.trim())
    .filter(Boolean);

  const combined = [...learned.examples, ...existingExamples]
    .map((s) => s.trim())
    .filter(Boolean);

  const uniqueExamples = Array.from(new Set(combined)).slice(0, 12);

  return {
    about: newAbout,
    style: learned.style.trim() || current.style,
    examples: uniqueExamples.join('\n'),
  };
}

export function getMatchMemory(settings: WingmanSettings, key: string | null): MatchMemory | null {
  if (!key) return null;
  return settings.matches[key] ?? null;
}
