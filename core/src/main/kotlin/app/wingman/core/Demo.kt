package app.wingman.core

/** Sample results for demo mode, so you can try Wingman before adding an API key. Nothing is read or sent. */
object Demo {
    val suggestions = Suggestions(
        pageType = "chat",
        matchName = "Ananya",
        conversation = listOf(
            ChatLine(fromMe = false, text = "Your opening move answer made me laugh 😂"),
            ChatLine(fromMe = true, text = "glad someone appreciates my humor"),
            ChatLine(fromMe = false, text = "Okay important question. Pani puri or biryani?"),
        ),
        stage = "your_turn",
        read = ChatRead(
            interest = "high",
            vibe = "playful, quick replies",
            summary = "She's engaged and joking around, and she just asked you a fun either-or question.",
            tip = "Answer her question with a bit of attitude, then toss one back.",
        ),
        replies = listOf(
            Reply("Playful tease", "ok but ranking pani puri above biryani is a bold take. defend yourself", "Picks up her food question and invites a fun argument she can win."),
            Reply("Curious", "that trek photo looks unreal, was that Triund? I've been wanting to do it", "Specific question about her photo, and easy for her to answer."),
            Reply("Sincere", "honestly your answer about learning pottery made me smile. how long have you been at it?", "Warm and genuine without being over the top."),
            Reply("Ask her out", "we clearly need a pani puri vs biryani taste test. free Saturday evening?", "Turns the running joke into a specific, low-pressure plan."),
            Reply("Low-key", "haha fair. what's your usual weekend like?", "Short and easy if you want to keep it relaxed."),
        ),
        caution = "",
    )

    val profile = ProfileAnalysis(
        name = "Ananya",
        age = "26",
        summary = "A product designer who loves food, weekend treks and has recently taken up pottery. Her prompts are funny and a little competitive.",
        vibe = "witty, outdoorsy, foodie",
        interests = listOf("trekking", "pottery", "street food", "design"),
        hooks = listOf(
            Hook("Trek photo on a mountain ridge", "photo", "Ask where it was and whether she'd do it again."),
            Hook("Prompt: 'Pani puri is a personality trait'", "prompt", "Playfully disagree and challenge her to a taste test."),
            Hook("Learning pottery", "bio", "Ask what the worst thing she's made so far is."),
        ),
        commonGround = listOf("You both like weekend trips out of the city"),
        avoid = listOf("Generic 'hey beautiful' openers", "Commenting only on her looks"),
        openers = listOf(
            Opener("be honest, how many lopsided bowls before the first good one?", "Light teasing about something she's proud of."),
            Opener("pani puri as a personality trait is valid. what's the best stall you've found?", "Agrees with her joke and asks for a recommendation."),
            Opener("that ridge photo looks unreal, where was that?", "Simple, specific and easy to answer."),
        ),
    )

    val aboutMe = AboutMe(
        about = "Software engineer in Bangalore. Into football, cooking and weekend road trips. Looking for something real.",
        interests = listOf("football", "cooking", "road trips"),
        style = "Short messages, mostly lowercase, dry humor, the occasional 😂.",
        examples = listOf("glad someone appreciates my humor", "haha fair point", "ok that's actually impressive"),
    )

    fun tweak(text: String): String = text.trimEnd('.', '!', '?', ' ') + " 😄"
}
