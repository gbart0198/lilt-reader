package dev.lilt

// What For You may draw on. Being listed here costs nothing: scout() decides which few feeds are worth a request.
// The first feed of a topic is the one Welcome follows for it. All were read successfully on 28 December 2026.
// "#page" marks a site without a feed, whose index page is read instead (see Listing.kt).
private const val LISTING = """
# Technology
Ars Technica | https://feeds.arstechnica.com/arstechnica/index
The Verge | https://www.theverge.com/rss/index.xml
Hacker News | https://hnrss.org/frontpage
TechCrunch | https://techcrunch.com/feed/
The Atlantic Technology | https://www.theatlantic.com/feed/channel/technology/
Wired | https://www.wired.com/feed/rss
Engadget | https://www.engadget.com/rss.xml
MIT Technology Review | https://www.technologyreview.com/feed/
IEEE Spectrum | https://spectrum.ieee.org/feeds/feed.rss
404 Media | https://www.404media.co/rss/
Rest of World | https://restofworld.org/feed/latest/
9to5Mac | https://9to5mac.com/feed/
9to5Google | https://9to5google.com/feed/
Android Authority | https://www.androidauthority.com/feed/
Android Police | https://www.androidpolice.com/feed/
MacRumors | https://feeds.macrumors.com/MacRumors-All
Daring Fireball | https://daringfireball.net/feeds/main
The Register | https://www.theregister.com/headlines.atom
ZDNET | https://www.zdnet.com/news/rss.xml
CNET | https://www.cnet.com/rss/news/
Gizmodo | https://gizmodo.com/feed
Tom's Hardware | https://www.tomshardware.com/feeds/all
Techdirt | https://www.techdirt.com/feed/
The Next Web | https://thenextweb.com/feed
Hackaday | https://hackaday.com/blog/feed/
Slashdot | https://rss.slashdot.org/Slashdot/slashdotMain
Krebs on Security | https://krebsonsecurity.com/feed/
BleepingComputer | https://www.bleepingcomputer.com/feed/
Schneier on Security | https://www.schneier.com/feed/atom/
Stratechery | https://stratechery.com/feed/
How-To Geek | https://www.howtogeek.com/feed/
The Markup | https://themarkup.org/feeds/rss.xml
Electronic Frontier Foundation | https://www.eff.org/rss/updates.xml
Guardian Technology | https://www.theguardian.com/technology/rss
BBC Technology | https://feeds.bbci.co.uk/news/technology/rss.xml
XDA | https://www.xda-developers.com/feed/
Liliputing | https://liliputing.com/feed/
Apple Newsroom | https://www.apple.com/newsroom/rss-feed.rss
Platformer | https://www.platformer.news/feed
Not Boring | https://www.notboring.co/feed | substack
Lenny's Newsletter | https://www.lennysnewsletter.com/feed | substack
Garbage Day | https://www.garbageday.email/feed
Digital Native | https://www.digitalnative.tech/feed | substack
The Generalist | https://www.generalist.com/feed | substack
Blood in the Machine | https://www.bloodinthemachine.com/feed | substack
# Science
Quanta Magazine | https://www.quantamagazine.org/feed/
ScienceAlert | https://www.sciencealert.com/feed
NASA | https://www.nasa.gov/feed/
Science News | https://www.sciencenews.org/feed
New Scientist | https://www.newscientist.com/feed/home/
Scientific American | https://www.scientificamerican.com/platform/syndication/rss/
Live Science | https://www.livescience.com/feeds/all
Phys.org | https://phys.org/rss-feed/
Nautilus | https://nautil.us/feed/
Smithsonian Science | https://www.smithsonianmag.com/rss/science-nature/
Knowable Magazine | https://knowablemagazine.org/rss
Big Think | https://bigthink.com/feed/
Popular Science | https://www.popsci.com/feed/
Discover Magazine | https://www.discovermagazine.com/rss/all
Undark | https://undark.org/feed/
Physics World | https://physicsworld.com/feed/
Eos | https://eos.org/feed
Ars Technica Science | https://feeds.arstechnica.com/arstechnica/science
Guardian Science | https://www.theguardian.com/science/rss
BBC Science | https://feeds.bbci.co.uk/news/science_and_environment/rss.xml
MIT News | https://news.mit.edu/rss/feed
Futurity | https://www.futurity.org/feed/
SciTechDaily | https://scitechdaily.com/feed/
Science Magazine | https://www.science.org/rss/news_current.xml
Our World in Data | https://ourworldindata.org/atom.xml
National Geographic | https://www.nationalgeographic.com/science#page
BBC Future | https://www.bbc.com/future#page
Experimental History | https://www.experimental-history.com/feed | substack
Asimov Press | https://www.asimov.press/feed | substack
The Intrinsic Perspective | https://www.theintrinsicperspective.com/feed | substack
Your Local Epidemiologist | https://yourlocalepidemiologist.substack.com/feed | substack
Owl Posting | https://www.owlposting.com/feed | substack
# Culture
Open Culture | https://www.openculture.com/feed
The Public Domain Review | https://publicdomainreview.org/rss.xml
Literary Hub | https://lithub.com/feed/
The New York Times Arts | https://rss.nytimes.com/services/xml/rss/nyt/Arts.xml
Guardian Culture | https://www.theguardian.com/culture/rss
Artnet News | https://news.artnet.com/feed
ARTnews | https://www.artnews.com/feed/
Messy Nessy | https://www.messynessychic.com/feed/
Mental Floss | https://www.mentalfloss.com/rss.xml
Smithsonian Arts | https://www.smithsonianmag.com/rss/arts-culture/
The Art Newspaper | https://www.theartnewspaper.com/rss.xml
Laughing Squid | https://laughingsquid.com/feed/
Neatorama | https://www.neatorama.com/feed
Boing Boing | https://boingboing.net/feed
PetaPixel | https://petapixel.com/feed/
Aperture | https://aperture.org/feed/
Feature Shoot | https://www.featureshoot.com/feed/
Language Log | https://languagelog.ldc.upenn.edu/nll/?feed=rss2
Hyperallergic | https://hyperallergic.com/latest/rss/
The Pudding | https://pudding.cool/feed/index.xml
The Culturist | https://www.theculturist.io/feed | substack
Blackbird Spyplane | https://www.blackbirdspyplane.com/feed | substack
Animation Obsessive | https://animationobsessive.substack.com/feed | substack
# Design
Colossal | https://www.thisiscolossal.com/feed/
Creative Boom | https://www.creativeboom.com/feed/
Dezeen | https://www.dezeen.com/feed/
ArchDaily | https://www.archdaily.com/feed
Design Milk | https://design-milk.com/feed/
designboom | https://www.designboom.com/feed/
Yanko Design | https://www.yankodesign.com/feed/
Swiss Miss | https://www.swiss-miss.com/feed
Print Magazine | https://www.printmag.com/feed/
Design Observer | https://designobserver.com/feed/
Booooooom | https://www.booooooom.com/feed/
Apartment Therapy | https://www.apartmenttherapy.com/main.rss
Nielsen Norman Group | https://www.nngroup.com/feed/rss/
UX Collective | https://uxdesign.cc/feed
Remodelista | https://www.remodelista.com/feed/
99% Invisible | https://feeds.simplecast.com/BqbsxVfO
It's Nice That | https://feeds2.feedburner.com/itsnicethat/SlXC
Design Lobster | https://designlobster.substack.com/feed | substack
# Nature
Mongabay | https://news.mongabay.com/feed/
Grist | https://grist.org/feed/
EarthSky | https://earthsky.org/feed/
Yale Environment 360 | https://e360.yale.edu/feed.xml
Inside Climate News | https://insideclimatenews.org/feed/
Carbon Brief | https://www.carbonbrief.org/feed/
bioGraphic | https://www.biographic.com/feed/
Audubon | https://www.audubon.org/rss.xml
Guardian Environment | https://www.theguardian.com/environment/rss
High Country News | https://www.hcn.org/feed/
The Revelator | https://therevelator.org/feed/
Heatmap | https://heatmap.news/feeds/feed.rss
Canary Media | https://www.canarymedia.com/rss.rss
The Weekly Anthropocene | https://sammatey.substack.com/feed | substack
Volts | https://www.volts.wtf/feed | substack
The Climate Brink | https://www.theclimatebrink.com/feed | substack
Sustainability by Numbers | https://www.sustainabilitybynumbers.com/feed | substack
Heated | https://heated.world/feed | substack
Chasing Nature | https://chasingnature.substack.com/feed | substack
# Ideas
Aeon | https://aeon.co/feed.rss
The Marginalian | https://www.themarginalian.org/feed/
Psyche | https://psyche.co/feed.rss
The Atlantic | https://www.theatlantic.com/feed/all/
Vox | https://www.vox.com/rss/index.xml
The New Yorker | https://www.newyorker.com/feed/everything
Noema | https://www.noemamag.com/feed/
Longreads | https://longreads.com/feed/
Works in Progress | https://www.worksinprogress.news/feed | substack
Astral Codex Ten | https://www.astralcodexten.com/feed | substack
Marginal Revolution | https://marginalrevolution.com/feed
The Conversation | https://theconversation.com/us/articles.atom
Kottke | https://feeds.kottke.org/main
Harper's | https://harpers.org/feed/
Asterisk | https://asteriskmag.com/feed
Farnam Street | https://fs.blog/feed/
Atlas Obscura | https://www.atlasobscura.com/feeds/latest
Daily Nous | https://dailynous.com/feed/
Philosophy Now | https://philosophynow.org/rss
3 Quarks Daily | https://3quarksdaily.com/feed
JSTOR Daily | https://daily.jstor.org/feed/
Greater Good | https://greatergood.berkeley.edu/rss
Quillette | https://quillette.com/rss/
Slate | https://slate.com/feeds/all.rss
Guardian Long Read | https://www.theguardian.com/news/series/the-long-read/rss
Hidden Brain | https://hiddenbrain.org/feed/
Quanta Mathematics | https://www.quantamagazine.org/mathematics/feed/
The Honest Broker | https://www.honest-broker.com/feed | substack
After Babel | https://www.afterbabel.com/feed | substack
Freddie deBoer | https://freddiedeboer.substack.com/feed | substack
Culture Study | https://annehelen.substack.com/feed | substack
Derek Thompson | https://www.derekthompson.org/feed | substack
Escaping Flatland | https://www.henrikkarlsson.xyz/feed | substack
# World
BBC News | https://feeds.bbci.co.uk/news/world/rss.xml
The Guardian | https://www.theguardian.com/world/rss
NPR | https://feeds.npr.org/1004/rss.xml
Al Jazeera | https://www.aljazeera.com/xml/rss/all.xml
Deutsche Welle | https://rss.dw.com/rdf/rss-en-all
France 24 | https://www.france24.com/en/rss
The New York Times World | https://rss.nytimes.com/services/xml/rss/nyt/World.xml
PBS NewsHour | https://www.pbs.org/newshour/feeds/rss/headlines
CBC News | https://www.cbc.ca/webfeed/rss/rss-topstories
ABC News Australia | https://www.abc.net.au/news/feed/51120/rss.xml
The Diplomat | https://thediplomat.com/feed/
Foreign Policy | https://foreignpolicy.com/feed/
Global Voices | https://globalvoices.org/feed/
Semafor | https://www.semafor.com/rss.xml
The Economist International | https://www.economist.com/international/rss.xml
Christian Science Monitor | https://rss.csmonitor.com/feeds/all
ProPublica | https://www.propublica.org/feeds/propublica/main
The Intercept | https://theintercept.com/feed/?lang=en
Reasons to be Cheerful | https://reasonstobecheerful.world/feed/
Good News Network | https://www.goodnewsnetwork.org/feed/
The Independent | https://www.independent.co.uk/news/world/rss
Bellingcat | https://www.bellingcat.com/feed/
Sky News | https://feeds.skynews.com/feeds/rss/world.xml
The Japan Times | https://www.japantimes.co.jp/feed/
Pew Research Center | https://www.pewresearch.org/feed/
Comment is Freed | https://samf.substack.com/feed | substack
Sinocism | https://sinocism.com/feed | substack
Drop Site News | https://www.dropsitenews.com/feed | substack
Phillips P. O’Brien | https://phillipspobrien.substack.com/feed | substack
# Engineering
Simon Willison | https://simonwillison.net/atom/everything/
Lobsters | https://lobste.rs/rss
The GitHub Blog | https://github.blog/feed/
Stack Overflow Blog | https://stackoverflow.blog/feed/
Cloudflare Blog | https://blog.cloudflare.com/rss/
Martin Fowler | https://martinfowler.com/feed.atom
Android Developers Blog | https://android-developers.googleblog.com/feeds/posts/default
Kotlin Blog | https://blog.jetbrains.com/kotlin/feed/
Rust Blog | https://blog.rust-lang.org/feed.xml
Go Blog | https://go.dev/blog/feed.atom
LWN | https://lwn.net/headlines/rss
Phoronix | https://www.phoronix.com/rss.php
CSS-Tricks | https://css-tricks.com/feed/
Smashing Magazine | https://www.smashingmagazine.com/feed/
Netflix TechBlog | https://netflixtechblog.com/feed
The Pragmatic Engineer | https://newsletter.pragmaticengineer.com/feed | substack
InfoQ | https://feed.infoq.com/
Raspberry Pi | https://www.raspberrypi.com/news/feed/
Meta Engineering | https://engineering.fb.com/feed/
Airbnb Engineering | https://medium.com/feed/airbnb-engineering
Stripe Blog | https://stripe.com/blog/feed.rss
Spotify Engineering | https://engineering.atspotify.com/feed
Slack Engineering | https://slack.engineering/feed/
Dropbox Tech | https://dropbox.tech/feed
Pinterest Engineering | https://medium.com/feed/pinterest-engineering
Shopify Engineering | https://shopify.engineering/blog.atom
Grab Tech | https://engineering.grab.com/feed.xml
Fly.io | https://fly.io/blog/feed.xml
Tailscale | https://tailscale.com/blog/index.xml
Jane Street | https://blog.janestreet.com/feed.xml
Figma | https://www.figma.com/blog/feed/atom.xml
Discord | https://discord.com/blog/rss.xml
Lyft Engineering | https://eng.lyft.com/feed
Canva Engineering | https://www.canva.dev/blog/engineering/feed.xml
Datadog Engineering | https://www.datadoghq.com/blog/engineering/index.xml
PlanetScale | https://planetscale.com/blog/feed.atom
Vercel | https://vercel.com/atom
Supabase | https://supabase.com/rss.xml
WebKit | https://webkit.org/feed/
Chrome Developers | https://developer.chrome.com/static/blog/feed.xml
AWS Architecture | https://aws.amazon.com/blogs/architecture/feed/
Microsoft DevBlogs | https://devblogs.microsoft.com/engineering-at-microsoft/feed/
Trail of Bits | https://blog.trailofbits.com/index.xml
Project Zero | https://googleprojectzero.blogspot.com/feeds/posts/default
Eli Bendersky | https://eli.thegreenplace.net/feeds/all.atom.xml
Jeff Geerling | https://www.jeffgeerling.com/blog.xml
Ken Shirriff | https://www.righto.com/feeds/posts/default
Xe Iaso | https://xeiaso.net/blog.rss
Raymond Chen | https://devblogs.microsoft.com/oldnewthing/feed
Armin Ronacher | https://lucumr.pocoo.org/feed.atom
Kotlin Weekly Android | https://www.zacsweers.dev/rss/
Honeycomb | https://www.honeycomb.io/feed
Sentry | https://blog.sentry.io/feed.xml
ClickHouse | https://clickhouse.com/rss.xml
Zed | https://zed.dev/blog.rss
Backblaze | https://www.backblaze.com/blog/feed/
Sebastian Raschka | https://magazine.sebastianraschka.com/feed | substack
Quanta Computer Science | https://www.quantamagazine.org/computer-science/feed/
Julia Evans | https://jvns.ca/atom.xml
Coding Horror | https://blog.codinghorror.com/rss/
Dan Luu | https://danluu.com/atom.xml
Overreacted | https://overreacted.io/rss.xml
Etsy Code as Craft | https://www.etsy.com/codeascraft/rss
Mozilla Hacks | https://hacks.mozilla.org/feed/
V8 | https://v8.dev/blog.atom
Google Developers | https://developers.googleblog.com/feeds/posts/default
Brendan Gregg | https://www.brendangregg.com/blog/rss.xml
Fabien Sanglard | https://fabiensanglard.net/rss.xml
Bartosz Ciechanowski | https://ciechanow.ski/atom.xml
Mitchell Hashimoto | https://mitchellh.com/feed.xml
antirez | https://antirez.com/rss
Lil'Log | https://lilianweng.github.io/index.xml
Linear | https://linear.app/rss/now.xml
Modal | https://modal.com/blog/atom.xml
Temporal | https://temporal.io/blog/feed.xml
PostHog | https://posthog.com/rss.xml
Neon | https://neon.com/blog/rss.xml
TigerBeetle | https://tigerbeetle.com/blog/atom.xml
Bun | https://bun.com/rss.xml
Deno | https://deno.com/feed
Astral | https://astral.sh/blog/rss.xml
Oxide | https://oxide.computer/blog/feed
Databricks | https://www.databricks.com/feed
Grafana Labs | https://grafana.com/blog/index.xml
Heroku | https://www.heroku.com/blog/feed/
Hillel Wayne | https://buttondown.com/hillelwayne/rss
Marc Brooker | https://brooker.co.za/blog/rss.xml
All Things Distributed | https://www.allthingsdistributed.com/atom.xml
ByteByteGo | https://blog.bytebytego.com/feed
Matklad | https://matklad.github.io/feed.xml
Anthropic Engineering | https://www.anthropic.com/engineering#page
Notion | https://www.notion.com/blog/topic/tech#page
Asana Engineering | https://asana.com/inside-asana/engineering-spotlight#page
Retool | https://retool.com/blog#page
Turso | https://turso.tech/blog#page
Antithesis | https://antithesis.com/blog/#page
Warp | https://www.warp.dev/blog#page
Better Engineers | https://betterengineers.substack.com/feed | substack
The Peterman Post | https://www.developing.dev/feed | substack
Architecture Weekly | https://www.architecture-weekly.com/feed | substack
Level Up Coding | https://blog.levelupcoding.com/feed | substack
Tech World With Milan | https://newsletter.techworld-with-milan.com/feed | substack
Strategize Your Career | https://strategizeyourcareer.com/feed | substack
Engineer's Codex | https://read.engineerscodex.com/feed | substack
The Hybrid Hacker | https://hybridhacker.email/feed | substack
Coding Challenges | https://codingchallenges.substack.com/feed | substack
AlgoMaster | https://blog.algomaster.io/feed | substack
The T-Shaped Dev | https://thetshaped.dev/feed | substack
Engineering Enablement | https://newsletter.getdx.com/feed | substack
The Engineering Manager | https://theengineeringmanager.substack.com/feed | substack
Computer, Enhance! | https://www.computerenhance.com/feed | substack
Confessions of a Code Addict | https://blog.codingconfessions.com/feed | substack
Craft Better Software | https://craftbettersoftware.com/feed | substack
Vu Trinh | https://vutr.substack.com/feed | substack
SeattleDataGuy | https://seattledataguy.substack.com/feed | substack
Effective Android | https://newsletter.jorgecastillo.dev/feed | substack
Refactoring | https://refactoring.fm/feed | substack
System Design Newsletter | https://newsletter.systemdesign.one/feed | substack
Tidy First? | https://newsletter.kentbeck.com/feed | substack
Architecture Notes | https://architecturenotes.co/feed | substack
Elevate | https://addyo.substack.com/feed | substack
Engineering Leadership | https://newsletter.eng-leadership.com/feed | substack
Data Engineering Weekly | https://www.dataengineeringweekly.com/feed | substack
Wes Kao | https://newsletter.weskao.com/feed | substack
# AI
Google DeepMind | https://deepmind.google/blog/rss.xml
OpenAI News | https://openai.com/news/rss.xml
Hugging Face | https://huggingface.co/blog/feed.xml
Import AI | https://importai.substack.com/feed | substack
One Useful Thing | https://www.oneusefulthing.org/feed | substack
Interconnects | https://www.interconnects.ai/feed | substack
Ars Technica AI | https://arstechnica.com/ai/feed/
The Verge AI | https://www.theverge.com/rss/ai-artificial-intelligence/index.xml
MIT News AI | https://news.mit.edu/rss/topic/artificial-intelligence2
Understanding AI | https://www.understandingai.org/feed | substack
Latent Space | https://www.latent.space/feed
Google Research | https://research.google/blog/rss/
Mistral AI | https://mistral.ai/news/rss
METR | https://metr.org/feed.xml
Apple Machine Learning | https://machinelearning.apple.com/rss.xml
Anthropic News | https://www.anthropic.com/news#page
Anthropic Research | https://www.anthropic.com/research#page
Cursor | https://cursor.com/blog#page
AI Snake Oil | https://www.normaltech.ai/feed | substack
Marcus on AI | https://garymarcus.substack.com/feed | substack
Don't Worry About the Vase | https://thezvi.substack.com/feed | substack
Dwarkesh Podcast | https://www.dwarkesh.com/feed | substack
ChinaTalk | https://www.chinatalk.media/feed | substack
The Algorithmic Bridge | https://www.thealgorithmicbridge.com/feed | substack
Hyperdimensional | https://www.hyperdimensional.co/feed | substack
# Space
Space.com | https://www.space.com/feeds/all
Universe Today | https://www.universetoday.com/feed
SpaceNews | https://spacenews.com/feed/
The Planetary Society | https://www.planetary.org/rss/articles
NASASpaceflight | https://www.nasaspaceflight.com/feed/
Spaceflight Now | https://spaceflightnow.com/feed/
Centauri Dreams | https://www.centauri-dreams.org/feed/
# Health
STAT | https://www.statnews.com/feed/
KFF Health News | https://kffhealthnews.org/feed/
NPR Health | https://feeds.npr.org/1128/rss.xml
Medical Xpress | https://medicalxpress.com/rss-feed/
Guardian Health | https://www.theguardian.com/society/health/rss
Guardian Wellness | https://www.theguardian.com/lifeandstyle/health-and-wellbeing/rss
Peter Attia | https://peterattiamd.com/feed/
BBC Health | https://feeds.bbci.co.uk/news/health/rss.xml
Science-Based Medicine | https://sciencebasedmedicine.org/feed/
PsyPost | https://www.psypost.org/feed/
Stronger by Science | https://www.strongerbyscience.com/feed/
Ground Truths | https://erictopol.substack.com/feed | substack
Sensible Medicine | https://www.sensible-med.com/feed | substack
# Business
NPR Business | https://feeds.npr.org/1006/rss.xml
Fast Company | https://www.fastcompany.com/latest/rss
Fortune | https://fortune.com/feed/
Business Insider | https://www.businessinsider.com/rss
CNBC | https://www.cnbc.com/id/100003114/device/rss/rss.html
MarketWatch | https://feeds.content.dowjones.io/public/rss/mw_topstories
The New York Times Business | https://rss.nytimes.com/services/xml/rss/nyt/Business.xml
Money Stuff | https://www.bloomberg.com/opinion/authors/ARbTQlRLRjE/matthew-s-levine.rss
Planet Money | https://www.npr.org/rss/podcast.php?id=510289
A Wealth of Common Sense | https://awealthofcommonsense.com/feed/
Of Dollars and Data | https://ofdollarsanddata.com/feed/
Mr. Money Mustache | https://www.mrmoneymustache.com/feed/
Noahpinion | https://www.noahpinion.blog/feed | substack
Construction Physics | https://www.construction-physics.com/feed | substack
Entrepreneur | https://www.entrepreneur.com/latest.rss
Inc. | https://www.inc.com/rss/
BBC Business | https://feeds.bbci.co.uk/news/business/rss.xml
Apricitas Economics | https://www.apricitas.io/feed | substack
Kyla Scanlon | https://kyla.substack.com/feed | substack
Paul Krugman | https://paulkrugman.substack.com/feed | substack
BIG by Matt Stoller | https://www.thebignewsletter.com/feed | substack
# Politics
Politico | https://rss.politico.com/politics-news.xml
NPR Politics | https://feeds.npr.org/1014/rss.xml
The Hill | https://thehill.com/homenews/feed/
The New York Times Politics | https://rss.nytimes.com/services/xml/rss/nyt/Politics.xml
Guardian US Politics | https://www.theguardian.com/us-news/us-politics/rss
BBC Politics | https://feeds.bbci.co.uk/news/politics/rss.xml
Reason | https://reason.com/latest/feed/
The Dispatch | https://thedispatch.com/feed/
SCOTUSblog | https://www.scotusblog.com/feed/
National Review | https://www.nationalreview.com/feed/
Mother Jones | https://www.motherjones.com/feed/
Letters from an American | https://heathercoxrichardson.substack.com/feed | substack
The Free Press | https://www.thefp.com/feed | substack
Silver Bulletin | https://www.natesilver.net/feed | substack
Strength In Numbers | https://www.gelliottmorris.com/feed | substack
Popular Information | https://popular.info/feed | substack
Persuasion | https://www.persuasion.community/feed | substack
Civil Discourse | https://joycevance.substack.com/feed | substack
# History
Smithsonian History | https://www.smithsonianmag.com/rss/history/
Archaeology Magazine | https://archaeology.org/feed/
HistoryExtra | https://www.historyextra.com/feed/
The History Blog | https://www.thehistoryblog.com/feed
Medievalists.net | https://www.medievalists.net/feed/
A Collection of Unmitigated Pedantry | https://acoup.blog/feed/
Futility Closet | https://www.futilitycloset.com/feed/
Age of Invention | https://www.ageofinvention.xyz/feed | substack
Res Obscura | https://resobscura.substack.com/feed | substack
Weird Medieval Guys | https://weirdmedievalguys.substack.com/feed | substack
# Books
The Paris Review | https://www.theparisreview.org/blog/feed/
Electric Literature | https://electricliterature.com/feed/
Book Riot | https://bookriot.com/feed/
The New York Times Books | https://rss.nytimes.com/services/xml/rss/nyt/Books.xml
Guardian Books | https://www.theguardian.com/books/rss
The Millions | https://themillions.com/feed
Reactor | https://reactormag.com/feed/
CrimeReads | https://crimereads.com/feed/
London Review of Books | https://www.lrb.co.uk/feeds/rss
Public Books | https://www.publicbooks.org/feed/
NPR Books | https://feeds.npr.org/1032/rss.xml
Words Without Borders | https://wordswithoutborders.org/feed/
Story Club with George Saunders | https://georgesaunders.substack.com/feed | substack
Counter Craft | https://countercraft.substack.com/feed | substack
The Biblioracle Recommends | https://biblioracle.substack.com/feed | substack
Personal Canon | https://www.personalcanon.com/feed | substack
# Film & TV
IndieWire | https://www.indiewire.com/feed/
Variety | https://variety.com/feed/
The Hollywood Reporter | https://www.hollywoodreporter.com/feed/
Deadline | https://deadline.com/feed/
Roger Ebert | https://www.rogerebert.com/feed
SlashFilm | https://www.slashfilm.com/feed/
The A.V. Club | https://www.avclub.com/rss
Collider | https://collider.com/feed/
Guardian Film | https://www.theguardian.com/film/rss
Den of Geek | https://www.denofgeek.com/feed/
MUBI Notebook | https://mubi.com/notebook/posts.atom
The Film Stage | https://thefilmstage.com/feed/
The Ankler | https://theankler.com/feed | substack
# Music
Pitchfork | https://pitchfork.com/feed/feed-news/rss
Stereogum | https://stereogum.com/feed/
Rolling Stone Music | https://www.rollingstone.com/music/feed/
Consequence | https://consequence.net/feed/
The Quietus | https://thequietus.com/feed/
NPR Music | https://feeds.npr.org/1039/rss.xml
Bandcamp Daily | https://daily.bandcamp.com/feed
Guardian Music | https://www.theguardian.com/music/rss
BrooklynVegan | https://www.brooklynvegan.com/feed/
MusicRadar | https://www.musicradar.com/feeds/all
Synthtopia | https://www.synthtopia.com/feed/
Loudwire | https://loudwire.com/feed/
JazzTimes | https://jazztimes.com/feed/
Stat Significant | https://www.statsignificant.com/feed | substack
Can't Get Much Higher | https://www.cantgetmuchhigher.com/feed | substack
Tone Glow | https://toneglow.substack.com/feed | substack
Flow State | https://www.flowstate.fm/feed | substack
# Games
Polygon | https://www.polygon.com/feed/
Kotaku | https://kotaku.com/rss
Rock Paper Shotgun | https://www.rockpapershotgun.com/feed
Eurogamer | https://www.eurogamer.net/feed
IGN | https://feeds.feedburner.com/ign/all
Game Developer | https://www.gamedeveloper.com/rss.xml
Nintendo Life | https://www.nintendolife.com/feeds/latest
Time Extension | https://www.timeextension.com/feeds/latest
GamesRadar | https://www.gamesradar.com/rss/
Aftermath | https://aftermath.site/feed
Tabletop Gaming | https://www.boardgamequest.com/feed/
VGC | https://www.videogameschronicle.com/feed/
GamesIndustry.biz | https://www.gamesindustry.biz/feed
Destructoid | https://www.destructoid.com/feed/
Push Square | https://www.pushsquare.com/feeds/latest
GameDiscoverCo | https://newsletter.gamediscover.co/feed | substack
Game File | https://www.gamefile.news/feed | substack
# Sport
BBC Sport | https://feeds.bbci.co.uk/sport/rss.xml
Guardian Sport | https://www.theguardian.com/sport/rss
ESPN | https://www.espn.com/espn/rss/news
ESPN NBA | https://www.espn.com/espn/rss/nba/news
Defector | https://defector.com/feed
CBS Sports | https://www.cbssports.com/rss/headlines/
SB Nation | https://www.sbnation.com/rss/index.xml
Yahoo Sports | https://sports.yahoo.com/rss/
FanGraphs | https://blogs.fangraphs.com/feed/
Autosport | https://www.autosport.com/rss/f1/news/
Cyclingnews | https://www.cyclingnews.com/feeds.xml
Climbing | https://www.climbing.com/feed/
Outside | https://www.outsideonline.com/feed/
iRunFar | https://www.irunfar.com/feed
Hoops Rumors | https://www.hoopsrumors.com/feed
The Equalizer | https://equalizersoccer.com/feed/
JoeBlogs | https://www.joeposnanski.com/feed | substack
Neil Paine | https://neilpaine.substack.com/feed | substack
Grace on Football | https://www.graceonfootball.com/feed | substack
# Food
Eater | https://www.eater.com/rss/index.xml
Smitten Kitchen | https://smittenkitchen.com/feed/
Bon Appetit | https://www.bonappetit.com/feed/rss
David Lebovitz | https://www.davidlebovitz.com/feed/
Minimalist Baker | https://minimalistbaker.com/feed/
Budget Bytes | https://www.budgetbytes.com/feed/
Guardian Food | https://www.theguardian.com/food/rss
The Takeout | https://www.thetakeout.com/feed/
101 Cookbooks | https://www.101cookbooks.com/feed
RecipeTin Eats | https://www.recipetineats.com/feed/
Sprudge | https://sprudge.com/feed
Perfect Daily Grind | https://perfectdailygrind.com/feed/
Civil Eats | https://civileats.com/feed/
The Kitchn | https://www.thekitchn.com/main.rss
Love and Lemons | https://www.loveandlemons.com/feed/
What To Cook When You Don’t Feel Like It | https://whattocook.substack.com/feed | substack
Vittles | https://www.vittlesmagazine.com/feed | substack
Kitchen Projects | https://kitchenprojects.substack.com/feed | substack
Snaxshot | https://www.snaxshot.com/feed | substack
# Travel
Smithsonian Travel | https://www.smithsonianmag.com/rss/travel/
Guardian Travel | https://www.theguardian.com/travel/rss
Condé Nast Traveler | https://www.cntraveler.com/feed/rss
AFAR | https://www.afar.com/rss
Nomadic Matt | https://www.nomadicmatt.com/travel-blog/feed/
The Points Guy | https://thepointsguy.com/feed/
One Mile at a Time | https://onemileatatime.com/feed/
Roads & Kingdoms | https://roadsandkingdoms.com/feed/
Adventure Journal | https://www.adventure-journal.com/feed/
View from the Wing | https://viewfromthewing.com/feed/
BBC Travel | https://www.bbc.com/travel/feed.rss
Shangrilogs | https://shangrilogs.substack.com/feed | substack
# Cars & Cities
Jalopnik | https://www.jalopnik.com/feed/
Electrek | https://electrek.co/feed/
InsideEVs | https://insideevs.com/rss/articles/all/
The Drive | https://www.thedrive.com/feed
Car and Driver | https://www.caranddriver.com/rss/all.xml/
Hagerty | https://www.hagerty.com/media/feed/
The Autopian | https://www.theautopian.com/feed/
Road & Track | https://www.roadandtrack.com/rss/all.xml/
CleanTechnica | https://cleantechnica.com/feed/
Streetsblog | https://usa.streetsblog.org/feed
Strong Towns | https://www.strongtowns.org/journal?format=rss
Motor1 | https://www.motor1.com/rss/articles/all/
Changing Lanes | https://www.changinglanesnewsletter.com/feed | substack
# Life
Lifehacker | https://lifehacker.com/feed/rss
Cup of Jo | https://cupofjo.com/feed/
Raptitude | https://www.raptitude.com/feed/
Gardenista | https://www.gardenista.com/feed/
Garden Rant | https://gardenrant.com/feed | substack
Tiny Buddha | https://tinybuddha.com/feed/
Cal Newport | https://calnewport.com/feed/
Austin Kleon | https://austinkleon.com/feed/ | substack
Popular Woodworking | https://www.popularwoodworking.com/feed/
Make: | https://makezine.com/feed/
The Art of Manliness | https://www.artofmanliness.com/feed/
Guardian Life and Style | https://www.theguardian.com/lifeandstyle/rss
Psychology Today | https://www.psychologytoday.com/us/front/feed
McSweeney's | https://feeds.feedburner.com/mcsweeneys
The Art of Noticing | https://robwalker.substack.com/feed | substack
Letters of Note | https://news.lettersofnote.com/feed | substack
Dense Discovery | https://www.densediscovery.com/feed/
"""

private const val LETTER = " | substack"
private val letters = LISTING.lineSequence().filter { it.endsWith(LETTER) }
    .mapTo(HashSet()) { it.removeSuffix(LETTER).substringAfterLast(" | ") }

/** Newsletters with their own address that the reader added. */
val foundLetters: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/** Substack newsletters, many of which live at an address of their own. */
fun isSubstack(url: String) = url in letters || url in foundLetters || url.substringAfter("://").substringBefore('/').endsWith(".substack.com")

val catalog: List<Feed> = buildList {
    var topic = ""
    for (line in LISTING.lineSequence()) when {
        line.startsWith("# ") -> topic = line.drop(2)
        " | " in line -> line.removeSuffix(LETTER).let { add(Feed(it.substringAfterLast(" | "), it.substringBeforeLast(" | "), topic)) }
    }
}
val catalogUrls: Set<String> = catalog.mapTo(HashSet()) { it.url }

val topics = catalog.map { it.topic }.distinct()

// Few enough to choose from at first launch.
val starters = listOf("Technology", "Science", "Culture", "Design", "Nature", "Ideas", "World",
    "Engineering", "Business", "Health", "Food", "Film & TV", "Music", "Games", "Sport")

/** The subject a topic is mostly about, for judging a feed before any of its stories are known. */
fun mainSubject(topic: String) = when (topic) {
    "Politics" -> "politics"
    "Space" -> "space"
    "AI" -> "AI"
    "Engineering" -> "software"
    "Health" -> "health"
    "Business" -> "business"
    "History" -> "history"
    "Books" -> "book"
    "Film & TV" -> "film and TV"
    "Music" -> "music"
    "Games" -> "gaming"
    "Sport" -> "sport"
    "Food" -> "food"
    "Travel" -> "travel"
    "Cars & Cities" -> "car"
    "Design" -> "design"
    else -> null
}

fun illustration(topic: String) = when (topic) {
    "Technology", "Engineering", "AI", "Games" -> R.drawable.tech
    "Science", "Space", "Health" -> R.drawable.ice
    "Culture", "Books", "Film & TV" -> R.drawable.rose
    "Design", "Food", "Cars & Cities" -> R.drawable.dune
    "Nature", "Sport" -> R.drawable.mist
    "Ideas", "Music", "History" -> R.drawable.veil
    "World", "Politics", "Travel" -> R.drawable.tide
    else -> R.drawable.dawn
}

fun symbol(topic: String) = when (topic) {
    "Technology", "AI" -> "cpu"
    "Engineering" -> "pen-tool"
    "Science" -> "orbit"
    "Space" -> "telescope"
    "Culture", "Politics" -> "landmark"
    "Design" -> "palette"
    "Nature" -> "leaf"
    "Ideas" -> "lightbulb"
    "World", "Travel" -> "earth"
    "Health" -> "atom"
    "Business" -> "newspaper"
    "History" -> "clock-3"
    "Books" -> "feather"
    "Film & TV", "Sport" -> "star"
    "Music" -> "headphones"
    "Games" -> "gamepad-2"
    "Food" -> "coffee"
    else -> "rss"
}
