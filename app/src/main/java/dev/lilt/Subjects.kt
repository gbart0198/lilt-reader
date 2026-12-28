package dev.lilt

// What a single story is about, as opposed to the broad topic of its feed. "Not interested" learns from
// these, so a political story in a technology feed counts against politics and not the feed.
// Labels complete the sentence "Fewer … stories".
private val vocabulary = mapOf(
    "politics" to """politics, political, politically, politician, geopolitics, geopolitical, president, presidency,
        presidential, election, electoral, voter, ballot, referendum, congress, congressional, congressman, congresswoman, senate,
        senator, lawmaker, legislator, legislation, legislature, parliament, parliamentary, prime minister, minister,
        chancellor, governor, mayor, republican, democrat, democracy, gop, maga, trump, biden, obama, kamala harris,
        jd vance, rubio, newsom, putin, netanyahu, starmer, macron, modi, xi jinping, erdogan, zelensky, white house,
        kremlin, downing street, supreme court, executive order, government, regime, authoritarian, authoritarianism,
        autocracy, fascism, fascist, populism, populist, liberalism, conservatism, far right, far left, right wing,
        left wing, partisan, bipartisan, immigration, immigrant, deport, deportation, deporting, deported, refugee,
        asylum seeker, tariff, trade war, export ban, export control, sanctions, diplomat, diplomacy, diplomatic, ambassador, foreign policy,
        european union, united nations, secretary general, brexit, protester, impeachment, geneva talks, midterms,
        labour party, tory, tories, coalition government, state department, justice department, pentagon, policymaker""",
    "war" to """war, warfare, wartime, civil war, missile, airstrike, air strike, drone strike, israeli strike, troops,
        soldier, military, ceasefire, invasion, invade, invading, nato, militant, militia, insurgent, jihadist,
        boko haram, islamic state, hezbollah, hamas, houthi, gaza, ukraine, ukrainian, israel, israeli, west bank,
        bombing, bombardment, genocide, nuclear weapon, terrorism, terrorist, hostage""",
    "crime" to """crime, criminal, murder, murdered, murderer, homicide, manslaughter, police, arrest, arrested, prison, jail,
        jailed, prosecutor, prosecution, convicted, rape, sexual assault, stabbing, gunman, mass shooting, fatally shoot,
        kidnapping, kidnapped, robbery, trafficking, cartel, fraudster, true crime, serial killer, lawsuit, sentenced""",
    "disaster" to """disaster, earthquake, hurricane, typhoon, cyclone, tornado, flood, flooding, landslide, mudslide, avalanche,
        tsunami, wildfire, crowd crush, stadium crush, concert crush, plane crash, train crash, shipwreck, death toll,
        factory blast, factory explosion, extreme weather""",
    "AI" to """ai, a i, artificial intelligence, chatbot, chatgpt, openai, anthropic, claude, gemini, copilot, llm, llms,
        language model, machine learning, neural net, neural network, deep learning, generative ai, deepmind, qwen,
        deepseek, mistral ai, xai, grok, agi, superintelligence, sam altman, ai chip, ai agent""",
    "gadget" to """gadget, smartphone, phone, iphone, ipad, macbook, android, pixel, galaxy s, laptop, tablet, headphones, earbuds,
        smartwatch, smart home, smart thermostat, smoke alarm, tv, tvs, roku, camera, kindle, e reader, wearable, hands on,
        apple, samsung, usb, charger, qualcomm, m4 max, deals, verge shopping, buying guide""",
    "software" to """software, programming, programmer, developer, open source, linux, kernel, compiler, database, api, github,
        rust, python, javascript, typescript, postgres, sqlite, kubernetes, docker, ansible, browser, firefox, chrome,
        windows 11, computer science, algorithm, codebase, coding, debugging, rss, show hn, self hosted, web app, apps""",
    "cybersecurity" to """cybersecurity, cyberattack, cyber, hack, hacker, hacking, hacked, malware, ransomware, trojan, data breach,
        breach, vulnerability, exploit, phishing, spyware, cryptography, encryption, zero day, surveillance, security""",
    "business" to """business, economy, economic, economics, economist, startup, venture capital, fundraising, investor, funding round,
        ipo, stock market, shares, inflation, recession, layoff, laid off, acquisition, merger, ceo, billionaire, revenue, profit,
        bank, banking, crypto, bitcoin, cryptocurrency, unicorns, antitrust, jobs market, retail, department store""",
    "social media" to """social media, tiktok, instagram, facebook, influencer, doomscrolling, youtube, youtuber, reddit, mastodon,
        bluesky, threads app, mosseri, zuckerberg, content creator, internet culture""",
    "car" to """car, automotive, automaker, ev, evs, electric car, electric vehicle, tesla, volkswagen, bmw, toyota, ford, rivian,
        self driving, robotaxi, waymo, transportation, truck, motorcycle, vehicle""",
    "health" to """health, healthcare, medicine, medical, doctor, patient, hospital, disease, cancer, tumor, vaccine, vaccination,
        virus, ebola, covid, measles, flu, antibiotic, drug trial, diabetes, dementia, alzheimer, blood pressure, obesity,
        ozempic, supplement, nutrition, diet, exercise, sleep, pregnancy, surgery, clinical trial, epidemic, pandemic,
        outbreak, lifespan, ageing, aging, ketamine, tuberculosis, public health""",
    "psychology" to """psychology, psychologist, psychological, mental health, anxiety, depression, therapy, therapist, trauma, adhd,
        autism, autistic, emotion, emotional, happiness, loneliness, mindfulness, consciousness, lucid dream, memory, grief,
        heartbreak, self help, wellbeing, well being, anger, attachment, habits""",
    "climate" to """climate, climate change, climate crisis, global warming, greenhouse gas, carbon, emissions, fossil fuel, renewable,
        solar power, wind and solar, solar panel, clean energy, clean power, energy transition, geothermal, fracking,
        heatwave, el niño, glacier, sea level, pollution, microplastics, epa, drought, environmental, energy, environment""",
    "wildlife" to """wildlife, animal, species, endangered, conservation, conservationist, biodiversity, bird, insect, beetle, fish, shark,
        whale, dolphin, elephant, tiger, lion, leopard, gorilla, chimpanzee, monkey, panda, bear, wolf, deer, caribou,
        manatee, turtle, frog, snake, dog, cat, orchid, fungi, forest, rainforest, logging, coral reef, ecosystem, plant,
        tree, ocean life, poaching, alligator, bee, butterfly, mammal, zoo, trees""",
    "space" to """space, astronomy, astronomer, astrophysics, planet, planetary, exoplanet, nasa, spacex, starship, starlink, rocket,
        spacecraft, astronaut, orbit, satellite, moon, lunar, mars, rover, mercury, jupiter, saturn, venus, asteroid,
        comet, meteor, meteorite, meteor shower, galaxy, nebula, supernova, black hole, hubble, webb telescope, telescope,
        cosmic, cosmos, constellation, stargazing, night sky, solar system, solar flare, sun news, aurora, apod, supermoon, star cluster""",
    "physics" to """physics, physicist, quantum, particle, gravity, relativity, superconductor, laser, dark matter, mathematics,
        mathematician, math, maths, theorem, geometry, topology, atomically, fusion reactor, chemistry, chemist""",
    "biology" to """biology, biologist, dna, gene, genetic, genome, evolution, evolutionary, protein, protein folding, bacteria,
        microbe, crispr, neuroscience, neuroscientist, brain, dinosaur, triceratops, fossil, paleontology, hominin, neanderthal""",
    "history" to """history, historian, historical, ancient, medieval, victorian, roman empire, world war, world war ii, cold war,
        archaeology, archaeologist, archaeological, unearthed, century old, 16th century, 17th century, 18th century, 19th century,
        renaissance, pharaoh, viking, manuscript, museum""",
    "philosophy" to """philosophy, philosopher, philosophical, plato, aristotle, kant, nietzsche, kierkegaard, stoic, stoicism, ethics,
        moral, morality, metaphysics, meaning of life, existential, zen""",
    "religion" to """religion, religious, faith, church, pope, vatican, bishop, nun, christian, christianity, catholic, evangelical,
        islam, muslim, mosque, jewish, judaism, buddhism, buddhist, hindu, bible, atheist, atheism, spirituality, theology,
        cult, heresy""",
    "art" to """art, artist, artwork, painting, painter, sculpture, sculptor, illustration, illustrator, illustrated, drawing,
        gallery, exhibition, mural, mosaic, collage, printmaking, ceramics, stained glass, embroidery, embroidered,
        textile, fiber art, photography, photographer, art history, watercolor, surrealism, craft, installation""",
    "design" to """design, designer, graphic design, typography, typeface, font, branding, brand identity, visual identity, rebrand,
        architecture, architect, pavilion, interior design, furniture, creative agency, packaging design""",
    "book" to """book, novel, novelist, author, literature, literary, literary criticism, poetry, poem, poet, fiction, memoir, essayist, reading list,
        library, bookstore, publisher, publishing, jane austen, dickens, borges, tolstoy, shakespeare, audiobook, lit hub""",
    "film and TV" to """film, movie, cinema, filmmaker, hollywood, screenplay, actor, actress, oscar, box office, television, tv show,
        tv series, netflix, hulu, disney, hbo, streaming, star wars, marvel, kubrick, christopher nolan, scorsese, eastwood,
        documentary, documentaries, sitcom, film and tv, entertainment""",
    "music" to """music, musician, musical, song, singer, songwriter, album, band, jazz, hip hop, rapper, opera, orchestra, composer,
        concert, guitar, violin, piano, spotify, vinyl, bowie, beatles, taylor swift, pop star, symphony""",
    "gaming" to """gaming, video game, game boy, nintendo, playstation, xbox, steam deck, esports, gamer, super mario, mario, zelda,
        minecraft, console war, board game, role playing game, games""",
    "sport" to """sport, football, footballer, soccer, premier league, nfl, nba, nhl, mlb, baseball, basketball, hockey, goalie, tennis,
        golf, cricket, rugby, olympics, olympic, world cup, formula one, formula 1, motorsport, motor sport, athlete,
        championship, quarterback, 49ers, super bowl, marathon, boxing, cycling, skater, skateboarding, horse riding""",
    "food" to """food, recipe, cooking, chef, restaurant, cuisine, baking, bread, cheese, wine, coffee, cocktail, negroni, beer,
        alcohol, dinner, kitchen, eating, energy drink""",
    "travel" to """travel, tourism, tourist, vacation, hotel, airline, flights, airport, destination, road trip, backpacking""",
    "family" to """parenting, parent, childcare, children, childhood, motherhood, fatherhood, marriage, wedding, divorce, dating,
        fertility, birth rate, families, doula"""
)

// Section names that are only telling when a publisher files a story under them.
private val sections = mapOf(
    "policy" to "politics", "regulation" to "politics", "us politics" to "politics", "uk politics" to "politics",
    "law" to "crime", "books" to "book", "tech" to "gadget", "photography" to "art", "society" to "family",
    "sun" to "space", "tonight" to "space", "astronomy essentials" to "space", "oceans" to "wildlife", "nature" to "wildlife",
    "economics" to "business", "markets" to "business", "movies" to "film and TV", "tv" to "film and TV", "games" to "gaming"
)

// Everyday phrases that contain a telling word without being about it.
private val figurative = setOf("hacker news", "privacy policy", "cookie policy", "leapfrog", "leap frog", "tech bear",
    "war on christmas", "social security", "food for thought", "work of art", "state of the art", "culture war", "by the book",
    "in the wake of", "book now", "phone number", "security guard", "pet project")

private val lexicon = buildMap {
    for (phrase in figurative) put(phrase, "")
    for ((subject, words) in vocabulary) for (term in words.split(',')) {
        val key = term.trim().replace(Regex("""\s+"""), " ")
        if (key.isNotEmpty()) put(key, subject)
    }
}
private val longest = lexicon.keys.maxOf { key -> key.count { it == ' ' } + 1 }
internal val address = Regex("""(?:https?://|www\.)\S+""")
private val token = Regex("""[\p{L}\p{M}\p{N}]+""")

private fun lookup(key: String, filed: Boolean): String? = sections[key].takeIf { filed } ?: lexicon[key]

/** Finds known terms, letting a phrase win over its words: "Star Wars" is not a war. */
private fun mentions(text: String, filed: Boolean = false): Map<String, String> = buildMap {
    val words = token.findAll(text.lowercase().replace(address, " ").replace("’s", "").replace("'s", "")).map { it.value }.toList()
    var i = 0
    while (i < words.size) {
        var used = 1
        for (n in minOf(longest, words.size - i) downTo 1) {
            val phrase = words.subList(i, i + n).joinToString(" ")
            val singular = phrase.removeSuffix("s").takeIf { it.length > 2 && it.length < phrase.length }
            val key = phrase.takeIf { lookup(it, filed) != null }
                ?: singular?.takeIf { lookup(it, filed) != null } ?: continue
            lookup(key, filed)!!.let { if (it.isNotEmpty()) put(key, it) }
            used = n
            break
        }
        i += used
    }
}

private fun String.path(): List<String> = substringAfter("://", "").substringBefore('?').substringBefore('#')
    .trimEnd('/').split('/').drop(1).dropLast(1).filter { part -> part.any { it.isLetter() } }.map { it.replace('-', ' ') }

/**
 * Up to three subjects, each with its strength relative to the strongest (which is 1).
 * Empty when nothing is recognized: better to say so than to teach Discover the wrong thing.
 */
fun subjects(story: Story): Map<String, Double> {
    val scores = mutableMapOf<String, Double>()
    fun add(found: Map<String, String>, weight: Double, most: Double) {
        for ((subject, hits) in found.values.groupingBy { it }.eachCount())
            scores[subject] = (scores[subject] ?: 0.0) + minOf(hits * weight, most)
    }
    val filed = story.tags.split('\n').filter { it.isNotBlank() && it != PREVIEW } + story.link.path()
    add(filed.flatMap { mentions(it, true).entries }.associate { it.key to it.value }, 2.5, 5.0)
    add(mentions(story.title.take(300)), 2.0, 5.0)
    add(mentions(story.summary.take(450)), 1.0, 3.0)
    val best = scores.values.maxOrNull() ?: return emptyMap()
    // One passing word in a summary isn't what a story is about.
    if (best < 2) return emptyMap()
    return scores.entries.filter { it.value >= best * .5 }.sortedByDescending { it.value }.take(3)
        .associate { it.key to it.value / best }
}
