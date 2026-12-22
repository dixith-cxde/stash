package app.stash.bookmarks.domain.search

/**
 * Curated local synonym groups for smart search (no model, no network). Every word in a
 * group expands to the others as a lower-weight OR term. Single lowercase words only, so
 * each one maps straight onto an FTS5 prefix term.
 */
object Synonyms {
    val SYNONYM_GROUPS: List<List<String>> = listOf(
        // Content kinds
        listOf("pdf", "paper", "document", "doc", "ebook"),
        listOf("video", "youtube", "clip", "film", "movie", "vlog"),
        listOf("article", "post", "blog", "story", "essay", "writeup"),
        listOf("note", "memo", "jot", "notes"),
        listOf("photo", "image", "picture", "pic", "screenshot"),
        listOf("podcast", "episode", "audio", "show"),
        listOf("book", "novel", "ebook", "reading"),
        listOf("link", "url", "website", "site", "page", "webpage"),
        listOf("highlight", "quote", "excerpt", "snippet"),
        listOf("thread", "tweet", "toot", "post"),
        listOf("newsletter", "digest", "email"),
        listOf("slides", "deck", "presentation", "talk", "keynote"),
        listOf("course", "class", "lesson", "lecture", "tutorial"),
        listOf("guide", "howto", "tutorial", "walkthrough", "manual"),
        listOf("docs", "documentation", "reference", "manual", "api"),
        listOf("review", "critique", "opinion"),
        listOf("interview", "conversation", "qa"),
        listOf("research", "study", "paper", "thesis", "journal"),
        listOf("news", "headline", "report"),
        listOf("list", "checklist", "todo", "tasks"),
        listOf("template", "boilerplate", "starter"),
        listOf("tool", "app", "utility", "software"),
        listOf("library", "package", "module", "framework"),
        listOf("repo", "repository", "github", "source"),
        listOf("map", "location", "place", "directions"),
        listOf("chart", "graph", "plot", "diagram", "visualization"),

        // Food & home
        listOf("recipe", "cooking", "food", "dish", "meal", "cook"),
        listOf("baking", "bread", "cake", "pastry", "dessert"),
        listOf("restaurant", "cafe", "eatery", "dining", "bistro"),
        listOf("coffee", "espresso", "latte", "brew"),
        listOf("drink", "cocktail", "beverage", "wine", "beer"),
        listOf("vegan", "vegetarian", "plantbased"),
        listOf("home", "house", "apartment", "interior"),
        listOf("garden", "gardening", "plants", "plant"),
        listOf("diy", "craft", "handmade", "project"),
        listOf("clean", "cleaning", "tidy", "declutter"),

        // Tech
        listOf("code", "programming", "dev", "coding", "software", "developer"),
        listOf("javascript", "js", "typescript", "ts", "node"),
        listOf("react", "reactnative", "expo", "jsx"),
        listOf("python", "py", "django", "pandas"),
        listOf("android", "kotlin", "compose", "jetpack"),
        listOf("ios", "swift", "swiftui", "iphone"),
        listOf("css", "style", "stylesheet", "tailwind"),
        listOf("database", "db", "sql", "sqlite", "postgres"),
        listOf("api", "endpoint", "rest", "graphql"),
        listOf("bug", "error", "issue", "crash", "fix"),
        listOf("test", "testing", "jest", "spec", "qa"),
        listOf("deploy", "deployment", "release", "ship", "hosting"),
        listOf("server", "backend", "infra", "infrastructure"),
        listOf("frontend", "web", "browser", "html"),
        listOf("ai", "ml", "llm", "gpt", "neural"),
        listOf("security", "privacy", "encryption", "auth"),
        listOf("performance", "speed", "fast", "optimization", "perf"),
        listOf("linux", "unix", "terminal", "shell", "cli", "bash"),
        listOf("git", "github", "gitlab", "commit", "branch"),
        listOf("algorithm", "algorithms", "datastructures", "leetcode"),
        listOf("game", "gaming", "videogame", "games"),
        listOf("hardware", "gadget", "device", "electronics"),
        listOf("phone", "mobile", "smartphone", "android", "iphone"),
        listOf("laptop", "computer", "pc", "mac", "desktop"),

        // Design & creative
        listOf("design", "ui", "ux", "interface", "layout"),
        listOf("font", "typeface", "typography", "type"),
        listOf("color", "colour", "palette", "colors"),
        listOf("icon", "icons", "glyph", "symbol"),
        listOf("animation", "motion", "transition", "animate"),
        listOf("logo", "brand", "branding", "identity"),
        listOf("illustration", "drawing", "art", "sketch"),
        listOf("photography", "camera", "lens", "photo"),
        listOf("music", "song", "album", "playlist", "track"),
        listOf("inspiration", "ideas", "moodboard", "inspo"),
        listOf("writing", "writer", "author", "prose"),

        // Work & money
        listOf("work", "job", "career", "office"),
        listOf("job", "hiring", "resume", "cv", "interview"),
        listOf("meeting", "call", "agenda", "standup"),
        listOf("productivity", "workflow", "efficiency", "focus"),
        listOf("startup", "company", "business", "founder"),
        listOf("marketing", "seo", "ads", "growth"),
        listOf("money", "finance", "budget", "savings", "investing"),
        listOf("invest", "investing", "stocks", "portfolio"),
        listOf("tax", "taxes", "invoice", "receipt"),
        listOf("shopping", "buy", "purchase", "store", "shop", "deal"),
        listOf("gift", "present", "wishlist"),
        listOf("price", "cost", "cheap", "deal"),
        listOf("plan", "planning", "roadmap", "strategy"),
        listOf("idea", "ideas", "brainstorm", "concept"),

        // Life
        listOf("travel", "trip", "vacation", "holiday", "journey"),
        listOf("flight", "airline", "airport", "plane"),
        listOf("hotel", "stay", "airbnb", "hostel", "lodging"),
        listOf("health", "medical", "doctor", "wellness"),
        listOf("fitness", "workout", "exercise", "gym", "training"),
        listOf("run", "running", "jog", "marathon"),
        listOf("yoga", "meditation", "mindfulness", "breathing"),
        listOf("sleep", "rest", "insomnia", "nap"),
        listOf("diet", "nutrition", "calories", "protein"),
        listOf("mental", "anxiety", "stress", "therapy"),
        listOf("kids", "children", "parenting", "family", "baby"),
        listOf("pet", "dog", "cat", "puppy", "kitten"),
        listOf("car", "auto", "vehicle", "driving"),
        listOf("bike", "bicycle", "cycling"),
        listOf("learn", "learning", "education", "study", "school"),
        listOf("language", "vocabulary", "grammar", "translate"),
        listOf("history", "historical", "past", "archive"),
        listOf("science", "physics", "chemistry", "biology"),
        listOf("space", "astronomy", "nasa", "planet", "rocket"),
        listOf("climate", "environment", "sustainability", "green"),
        listOf("politics", "election", "government", "policy"),
        listOf("sport", "sports", "football", "soccer", "cricket", "basketball"),
        listOf("event", "conference", "meetup", "festival"),
        listOf("weather", "forecast", "rain", "temperature"),
        listOf("event", "calendar", "schedule", "date"),
        listOf("friend", "friends", "social", "community"),
        listOf("how", "howto", "guide", "tips"),
        listOf("tips", "tricks", "hacks", "advice"),
        listOf("free", "opensource", "oss", "gratis"),
        listOf("funny", "humor", "meme", "joke"),
    )

    /** word -> every other word that shares a group with it (built once, on first access). */
    val SYNONYMS: Map<String, List<String>> by lazy {
        val map = LinkedHashMap<String, LinkedHashSet<String>>()
        for (group in SYNONYM_GROUPS) {
            for (word in group) {
                val set = map.getOrPut(word) { LinkedHashSet() }
                for (other in group) {
                    if (other != word) set.add(other)
                }
            }
        }
        map.mapValues { (_, set) -> set.toList() }
    }
}
