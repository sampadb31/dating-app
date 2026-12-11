import type {
  AboutMe,
  ChatLine,
  DatingAppId,
  ProfileAnalysis,
  Reply,
  Suggestions,
  SuggestRequest,
  TweakId,
} from './types.ts';

export interface SampleScene {
  id: string;
  label: string;
  app: DatingAppId;
  pageType: 'chat' | 'profile';
  matchName: string;
  matchAge: string;
  matchBio: string;
  matchPrompts: { prompt: string; answer: string }[];
  matchTags: string[];
  messages: ChatLine[];
}

export const SAMPLE_SCENES: SampleScene[] = [
  {
    id: 'bumble-ananya',
    label: 'Bumble · Ananya (Chat)',
    app: 'bumble',
    pageType: 'chat',
    matchName: 'Ananya',
    matchAge: '26',
    matchBio: 'Product designer · loves weekend treks, street food & recently took up pottery.',
    matchPrompts: [
      { prompt: 'Pani puri is a personality trait', answer: 'Will defend this opinion over chai or biryani.' },
      { prompt: 'My ideal Sunday', answer: 'Early trail hike, lopsided pottery bowl, zero emails.' },
    ],
    matchTags: ['trekking', 'pottery', 'street food', 'design'],
    messages: [
      { fromMe: false, text: 'Your opening move answer made me laugh 😂' },
      { fromMe: true, text: 'glad someone appreciates my humor' },
      { fromMe: false, text: 'Okay important question. Pani puri or biryani?' },
    ],
  },
  {
    id: 'hinge-ananya-profile',
    label: 'Hinge · Ananya (Profile)',
    app: 'hinge',
    pageType: 'profile',
    matchName: 'Ananya',
    matchAge: '26',
    matchBio: 'Product designer in Bangalore. Recently took up pottery, still making mostly lopsided bowls.',
    matchPrompts: [
      { prompt: 'A non-negotiable for me', answer: 'Pani puri is a personality trait.' },
      { prompt: 'Photo caption · Mountain ridge', answer: 'Triund summit before the rain hit.' },
      { prompt: 'Currently learning', answer: 'Wheel pottery — 4 bowls down, 1 survives.' },
    ],
    matchTags: ['trekking', 'pottery', 'street food', 'design'],
    messages: [],
  },
  {
    id: 'tinder-riya',
    label: 'Tinder · Riya (Chat)',
    app: 'tinder',
    pageType: 'chat',
    matchName: 'Riya',
    matchAge: '25',
    matchBio: 'Architect · filter coffee loyalist · mountains > beaches.',
    matchPrompts: [
      { prompt: 'Two truths and a lie', answer: 'Hiked Triund solo, hate pineapple on pizza, speak 4 languages.' },
    ],
    matchTags: ['mountains', 'coffee', 'architecture', 'travel'],
    messages: [
      { fromMe: true, text: 'hey! loved your trek photos' },
      { fromMe: false, text: 'haha thanks, that was Triund' },
      { fromMe: false, text: 'are you more of a mountains or beaches person' },
    ],
  },
];

export const DEMO_SUGGESTIONS: Suggestions = {
  pageType: 'chat',
  matchName: 'Ananya',
  conversation: [
    { fromMe: false, text: 'Your opening move answer made me laugh 😂' },
    { fromMe: true, text: 'glad someone appreciates my humor' },
    { fromMe: false, text: 'Okay important question. Pani puri or biryani?' },
  ],
  stage: 'your_turn',
  read: {
    interest: 'high',
    vibe: 'playful, quick replies',
    summary: "She's engaged and joking around, and she just asked you a fun either-or question.",
    tip: 'Answer her question with a bit of attitude, then toss one back.',
  },
  replies: [
    {
      label: 'Playful tease',
      text: 'ok but ranking pani puri above biryani is a bold take. defend yourself',
      why: 'Picks up her food question and invites a fun argument she can win.',
    },
    {
      label: 'Curious',
      text: "that trek photo looks unreal, was that Triund? I've been wanting to do it",
      why: 'Specific question about her photo, and easy for her to answer.',
    },
    {
      label: 'Sincere',
      text: 'honestly your answer about learning pottery made me smile. how long have you been at it?',
      why: 'Warm and genuine without being over the top.',
    },
    {
      label: 'Ask her out',
      text: 'we clearly need a pani puri vs biryani taste test. free Saturday evening?',
      why: 'Turns the running joke into a specific, low-pressure plan.',
    },
    {
      label: 'Low-key',
      text: "haha fair. what's your usual weekend like?",
      why: 'Short and easy if you want to keep it relaxed.',
    },
  ],
  caution: '',
};

export const DEMO_PROFILE: ProfileAnalysis = {
  name: 'Ananya',
  age: '26',
  summary:
    'A product designer who loves food, weekend treks and has recently taken up pottery. Her prompts are funny and a little competitive.',
  vibe: 'witty, outdoorsy, foodie',
  interests: ['trekking', 'pottery', 'street food', 'design'],
  hooks: [
    {
      detail: 'Trek photo on a mountain ridge',
      source: 'photo',
      angle: "Ask where it was and whether she'd do it again.",
    },
    {
      detail: "Prompt: 'Pani puri is a personality trait'",
      source: 'prompt',
      angle: 'Playfully disagree and challenge her to a taste test.',
    },
    {
      detail: 'Learning pottery',
      source: 'bio',
      angle: "Ask what the worst thing she's made so far is.",
    },
  ],
  commonGround: ['You both like weekend trips out of the city'],
  avoid: ["Generic 'hey beautiful' openers", 'Commenting only on her looks'],
  openers: [
    {
      text: 'be honest, how many lopsided bowls before the first good one?',
      why: "Light teasing about something she's proud of.",
    },
    {
      text: "pani puri as a personality trait is valid. what's the best stall you've found?",
      why: 'Agrees with her joke and asks for a recommendation.',
    },
    {
      text: 'that ridge photo looks unreal, where was that?',
      why: 'Simple, specific and easy to answer.',
    },
  ],
};

export const DEMO_ABOUT_ME: AboutMe = {
  about: 'Software engineer in Bangalore. Into football, cooking and weekend road trips. Looking for something real.',
  interests: ['football', 'cooking', 'road trips'],
  style: 'Short messages, mostly lowercase, dry humor, the occasional 😂.',
  examples: ['glad someone appreciates my humor', 'haha fair point', "ok that's actually impressive"],
};

export function buildDemoSuggestions(
  matchName: string,
  pageType: 'chat' | 'profile',
  conversation: ChatLine[],
  req: SuggestRequest
): Suggestions {
  if (pageType === 'profile') {
    const baseOpeners: Reply[] = DEMO_PROFILE.openers.map((o, idx) => ({
      label: idx === 0 ? 'Prompt · Pottery' : idx === 1 ? 'Prompt · Street food' : 'Photo · Mountain ridge',
      text: o.text,
      why: o.why,
    }));
    const extras: Reply[] = [
      {
        label: 'Playful challenge',
        text: 'bold claim about pani puri. name your top stall and I will judge fairly',
        why: 'Matches her competitive humor and starts an easy back-and-forth.',
      },
      {
        label: 'Weekend vibe',
        text: 'early hike + pottery + zero emails is elite Sunday planning. which trail next?',
        why: 'Picks up her Sunday prompt with a concrete follow-up.',
      },
    ];
    return {
      pageType: 'profile',
      matchName: matchName || DEMO_PROFILE.name,
      conversation: [],
      stage: 'opener',
      read: {
        interest: 'unclear',
        vibe: DEMO_PROFILE.vibe,
        summary: DEMO_PROFILE.summary,
        tip: 'Comment on one specific prompt or photo instead of a generic hello.',
      },
      replies: [...baseOpeners, ...extras].slice(0, req.count),
      caution: '',
    };
  }

  let pool: Reply[] = [...DEMO_SUGGESTIONS.replies];

  if (matchName.toLowerCase() === 'riya') {
    pool = [
      {
        label: 'Playful tease',
        text: 'mountains, obviously. beaches are just sand trying to get into everything',
        why: 'Takes a playful stance on her either-or question.',
      },
      {
        label: 'Curious',
        text: 'mountains win every time. how rough was the Triund climb when you went?',
        why: 'Answers directly and invites her to share her Triund story.',
      },
      {
        label: 'Ask her out',
        text: 'mountains for the view, filter coffee for survival. want to debate this over coffee this weekend?',
        why: 'Connects her bio details to a relaxed meetup idea.',
      },
      {
        label: 'Chill',
        text: 'definitely mountains. what trail is next on your list?',
        why: 'Short, relaxed, and keeps the momentum going.',
      },
      {
        label: 'Warm',
        text: 'mountains hands down — nothing beats cold air after a long climb. you?',
        why: 'Warm and conversational without feeling scripted.',
      },
    ];
  }

  if (req.tone === 'PLAYFUL') {
    pool = pool.map((r, i) =>
      i === 0 ? r : { ...r, label: `Playful · ${r.label}` }
    );
  } else if (req.tone === 'FLIRTY') {
    pool = [
      {
        label: 'Flirty tease',
        text: 'biryani for dinner, pani puri as the late-night tiebreaker. you buying or am I?',
        why: 'Confident and playful while nudging toward hanging out.',
      },
      ...pool.slice(1),
    ];
  } else if (req.tone === 'CHILL') {
    pool = [
      {
        label: 'Low-key',
        text: 'biryani easily, no contest. where do you stand?',
        why: 'Short, easygoing, and tosses the question right back.',
      },
      ...pool.slice(1),
    ];
  }

  if (req.towardDate) {
    const dateOption: Reply = {
      label: 'Ask her out',
      text:
        matchName.toLowerCase() === 'riya'
          ? 'let’s settle mountains vs beaches over filter coffee. free Saturday afternoon?'
          : 'we clearly need a pani puri vs biryani taste test. free Saturday evening?',
      why: 'Turns the running joke into a specific, low-pressure plan.',
    };
    pool = [dateOption, ...pool.filter((r) => r.label !== 'Ask her out')];
  }

  if (req.intent.trim()) {
    const intent = req.intent.trim();
    pool = [
      {
        label: 'Your angle',
        text: `honestly ${intent} — want to make a plan around that?`,
        why: `Directly weaves in "${intent}" while keeping the tone natural.`,
      },
      {
        label: 'Playful spin',
        text: `good timing because ${intent}. think you can keep up?`,
        why: `Light, teasing way to bring up "${intent}".`,
      },
      ...pool,
    ];
  }

  const convo = conversation.length > 0 ? conversation : DEMO_SUGGESTIONS.conversation;

  return {
    ...DEMO_SUGGESTIONS,
    matchName: matchName || DEMO_SUGGESTIONS.matchName,
    conversation: convo,
    replies: pool.slice(0, req.count),
  };
}

export function applyDemoTweak(text: string, tweak: TweakId): string {
  const clean = text.trim().replace(/[.!? ]+$/, '');
  switch (tweak) {
    case 'SHORTER': {
      const first = clean.split(/[.?!]/)[0] ?? clean;
      return `${first.trim()} 😄`;
    }
    case 'FUNNIER':
      return `${clean} (choose carefully, friendships have ended over less) 😄`;
    case 'BOLDER':
      return `${clean} — and loser buys the first round`;
    case 'SOFTER':
      return `haha ${clean.toLowerCase()}, curious what you'd pick`;
    case 'DIFFERENT':
      return `bold take, I respect it — what's the story behind that?`;
  }
}
