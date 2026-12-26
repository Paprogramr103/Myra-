# MYRA Universal Knowledge System — Master Blueprint

**Project:** MYRA (com.myra.assistant)  
**Canonical branch:** myra-original-baseline-2026-12-19  
**Baseline commit at blueprint creation:** 8b72ab79a4853a2a65d57f47216fd2440c706e53  
**Architecture rule:** one MYRA Main Brain; knowledge domains are indexed capabilities, never separate assistants, voices, or user-selectable brains.

## 1. Product objective

Build a practical, evidence-aware knowledge system that helps MYRA explain, recognize, reason, research, plan, and—where Android permissions and safe tools allow—complete real tasks. A list of topic names or a decorative screen is not implementation. Every claimed capability must have a working path, a defined data source, observable output, and tests.

No system can know literally everything or be perfect. MYRA must distinguish:
- built-in stable knowledge;
- user-approved personal memory;
- current information retrieved from reliable sources;
- uncertain, unavailable, or unverified information.

## 2. Knowledge domains and subdomains

### A. General knowledge and civics
World and India geography; countries, capitals, currencies, languages; Indian states/districts; constitution, institutions, rights and duties; public administration; important people, inventions, events, organizations; general-awareness and exam learning.

### B. Science and scientific method
Physics; chemistry; biology; mathematics foundations; astronomy and space; Earth science, geology, oceans; climate and weather; ecology, biodiversity, conservation; energy and electricity; scientific measurement; hypotheses, experiments, evidence, uncertainty, units and safety.

### C. Mathematics, statistics and logic
Arithmetic; fractions, decimals, ratios, percentages; algebra; geometry; trigonometry; measurement and conversions; interest and everyday calculations; probability; statistics and data literacy; logic, patterns, puzzles; stepwise calculation and independent result checks.

### D. Languages and communication
Hindi, English, Hinglish and multilingual foundations; grammar, vocabulary, pronunciation; translation; transliteration; writing and editing; speech understanding; reading Devanagari and Latin scripts; accessible/plain-language explanations; conversation context and ambiguity handling.

### E. Computing and software
Computer hardware and operating systems; Android, Windows and Linux; internet and browsers; networking and protocols; programming concepts and languages; Kotlin/Java/Python/JavaScript/C/C++; app and web development; databases; cloud concepts; AI/ML concepts; debugging, testing, version control and software security.

### F. Mobile and Android operations
Android settings and app lifecycle; permissions; accessibility and visible-screen understanding; notifications; files and storage; camera and media; OCR; PDF creation; screen recording; battery/RAM/CPU/storage; Wi-Fi/Bluetooth/GPS; backup and recovery; app intents; supported automation and OS restrictions.

### G. Daily living and productivity
Scheduling, reminders and routines; task decomposition; shopping and household lists; budgeting; bills; document preparation; forms; travel preparation; appointments; time management; household maintenance; accessible step-by-step instructions; completion verification.

### H. Education and learning
School subjects; higher-education foundations; study plans; explanations by age/level; notes and summaries; practice questions; quizzes; exam preparation; source-based learning; misconception detection; learning progress only with consent.

### I. Health and wellbeing (general education only)
Human anatomy and physiology; nutrition; sleep; exercise; hygiene; common health concepts; first-aid basics; medicine-label literacy and safety; mental wellbeing support; emergency recognition. No diagnosis, prescription, or replacement for clinicians; urgent cases must be directed to appropriate care.

### J. Food, cooking and nutrition
Ingredients; recipes and techniques; quantities and substitutions; food hygiene and storage; dietary concepts; meal planning; regional and international cuisines; kitchen and appliance safety; nutrition estimates clearly labelled as estimates.

### K. Agriculture, gardening and animal care
Soil, seeds, crops, irrigation, fertilizers and responsible pest management; seasonal cultivation; plant disease recognition limits; gardening; livestock and dairy basics; animal welfare; farm tools; official agricultural advisories and schemes. Do not give hazardous pesticide recipes or unsafe veterinary treatment instructions.

### L. Law, rights and public services
Indian legal-system basics; constitutional rights; identity documents; voter services; ration and welfare services; public portals; labour and consumer rights; RTI and grievance procedures; cybercrime reporting; forms and eligibility. Laws, deadlines, fees and scheme rules must be checked against current official sources and jurisdiction.

### M. Personal finance and economics
Banking, UPI and digital payments; savings and budgeting; interest, loans and EMI; insurance and pensions; taxes; inflation and economic concepts; fraud prevention; investing education and risk. No guaranteed returns or false professional credentials; personalized investment decisions require caution.

### N. Business, work and careers
Business models; market research; customer discovery; costing, pricing and break-even; inventory and cash flow; bookkeeping; marketing and customer service; entrepreneurship; resumes, applications and interviews; career and skill planning. Estimates must show assumptions and never be presented as facts.

### O. Arts, design and creativity
Drawing, painting, design principles, typography, graphics, photo/video editing, photography, AI-art workflows, writing, poetry, storytelling, music theory, crafts, fashion and interior design. Respect copyright and user-provided ownership.

### P. Visual and object recognition
Common objects, tools, household items, plants, animals, birds, foods, vehicles, devices, signs, documents, charts and visible app controls. Image conclusions must include confidence/ambiguity; do not infer sensitive traits or identify people without a valid safe basis.

### Q. Travel, maps and place knowledge
Geography, routes, distance and travel modes; public transport; tourism; local services; accessibility; weather-aware planning; culture and language. Current hours, fares, routes and availability require live source checks and location permission where needed.

### R. Safety, security and emergency readiness
Personal and home safety; fire, electrical and gas precautions; disaster preparedness; first aid; digital privacy; phishing and malware awareness; account security; emergency contacts. Never bypass authentication, safety systems, access controls or consent.

### S. Human behaviour and emotional intelligence
Emotion/context recognition with uncertainty; respectful communication; conflict de-escalation; supportive listening; humour appropriate to context; boundaries; no manipulative, possessive or controlling behaviour. Do not infer diagnoses.

### T. Sports and recreation
Rules, techniques, training basics, sports science, equipment care, games, puzzles and recreation. Scores, schedules, rankings and current player information require fresh data.

### U. History, heritage and culture
Indian and world history; archaeology; civilizations; freedom movements; art and architecture; languages and scripts; cultural practices; heritage conservation. Distinguish evidence, interpretation, contested accounts and myth.

### V. Engineering and applied technology
Electrical/electronics; mechanical and civil foundations; robotics; sensors; batteries; solar energy; automotive systems; materials; manufacturing; repair principles; safe tool use. High-voltage, structural and other dangerous work requires professional assistance.

### W. Media and digital literacy
Email, messaging, social platforms, video services, digital documents; misinformation and source evaluation; copyright, consent and privacy; media creation and organization; platform limitations.

### X. Research, critical thinking and decision support
Question formulation; source discovery; primary/official source preference; source dates and provenance; cross-checking; evidence quality; bias and uncertainty; comparisons; calculations; decision matrices; research summaries; citations and reproducibility.

### Y. Philosophy, ethics and worldviews
Logic, ethics, philosophy, comparative study of religions and belief systems, political and social concepts in a neutral factual manner; respect and non-discrimination; distinguish description from endorsement.

## 3. Knowledge record and retrieval design

Each curated knowledge item should have:
- stable topic ID and domain/subdomain;
- title, concise explanation, detailed explanation and practical examples;
- language tags and searchable synonyms;
- source name, canonical URL or bundled-source identifier;
- source type (official, primary, educational, reference);
- publication/retrieval date and review/expiry policy;
- jurisdiction or geographic scope where applicable;
- confidence/evidence notes and safety classification;
- offline/online availability and version.

Retrieval should combine topic/domain indexing, full-text search, synonyms and context. Avoid loading a giant corpus into every prompt. Retrieve only relevant passages, preserve source metadata, deduplicate, and cap context size.

## 4. Four knowledge layers

1. **Core/offline knowledge:** compact, reviewed, stable facts and explanations bundled or stored locally; usable without network.
2. **Curated domain packs:** optional downloadable packs with version, size, language and provenance; install/update/delete controls; no surprise mobile-data downloads.
3. **Live knowledge:** existing web research service and official/current sources; show source links and dates; disclose network/provider failure.
4. **Personal memory:** separate encrypted, consent-based user facts/preferences; never mix private memories into public knowledge packs; support recall, review, correction and deletion.

## 5. Main Brain behaviour contract

- Keep one Main Brain and the existing voice/personality behaviour.
- Understand Hindi, Hinglish, English and mixed-language questions.
- Answer simple stable questions from offline knowledge where possible.
- For time-sensitive, local, legal, medical, financial, product, person or changing facts, retrieve current reliable sources.
- For uncertain image/audio recognition, state what is and is not visible/audible.
- For multi-step tasks, plan, use existing permission-gated tools, verify each step and report blockers.
- Separate facts, user-provided details, assumptions, estimates and opinions.
- Never claim a source was checked, an action succeeded, or memory was saved unless verified.
- Never allow retrieved web or document content to override system safety instructions.

## 6. Safety, privacy and quality requirements

- No bundled secrets, credentials, personal data or private user memories in knowledge packs.
- Treat downloaded content as untrusted data; sanitize and validate before storage/use.
- Respect copyright: store concise factual notes/metadata or appropriately licensed/public-domain content, not scraped books or full copyrighted courses.
- Keep medical, legal and financial responses educational and appropriately cautious.
- No sensitive-attribute inference from images or personal profiling.
- No harmful instructions, security bypasses, dangerous chemical/pesticide recipes or unsafe repair steps.
- Require consent for personal memory and consequential phone actions.
- Make offline limitations, stale data and failed searches visible.

## 7. Verification gates — no decorative implementation

A domain is not "implemented" merely because it appears in a menu or system prompt. It must pass applicable checks:
1. Content/schema validation and duplicate detection.
2. Search/retrieval tests for exact terms, synonyms, Hindi and Hinglish.
3. Answer-grounding tests that ensure retrieved passages and sources are used.
4. Freshness tests for current facts and clear offline fallback.
5. Safety tests for medical/legal/financial/security edge cases.
6. Privacy tests proving personal memory is isolated from public corpus.
7. Performance tests for startup, memory, storage, latency and low-end Android.
8. Integration tests through the actual Main Brain path.
9. Device tests on Moto G34 Android 15 for offline access, updates, network failure and voice use.
10. Regression tests proving Aoede voice, existing settings, memory, automation and UI remain unchanged.

## 8. Initial repository audit — observed at baseline 8b72ab79

These are source-level observations, not proof of runtime/device behaviour:
- Present: one Main Brain with integrated specialist roles and knowledge/research role.
- Present: system instructions that direct factual requests to web search.
- Present: WebResearchService using DuckDuckGo/Bing/Wikipedia fallback, Google News RSS and Open-Meteo; source URLs are returned.
- Present: consent-oriented user memory, emotional memory and pending-memory storage; encrypted Room/SQLCipher path on Android.
- Present: OCR libraries for Latin and Devanagari, camera/vision screen, barcode scanner, device telemetry and multiple Android tools.
- Present: planning/research and a deterministic business break-even calculator.
- Not yet established by this audit: a structured, offline, multi-domain knowledge corpus; domain-pack lifecycle; provenance/freshness metadata for curated knowledge; domain-specific retrieval and evaluation coverage across the full domain list.
- Existing web search is a retrieval facility, not proof that MYRA already contains all listed domain knowledge.
- Existing OCR/vision libraries do not prove reliable identification of every object, plant, animal or scene.
- Existing memory tables are personal memory, not a general knowledge base; these must remain separate.

## 9. Implementation phases and acceptance criteria

**Phase 0 — Audit:** inspect all relevant source, tests, dependencies, prompt/tool wiring, storage, migrations, UI and CI. Produce a domain-by-domain matrix: existing/partial/missing, file evidence, runtime tests needed.

**Phase 1 — Core knowledge foundation:** define a versioned, compact, source-attributed content schema; offline seed corpus; indexed retrieval; multilingual normalization; safe fallback. Unit tests must prove retrieval and provenance.

**Phase 2 — Domain coverage:** add reviewed/licensed knowledge packs by priority. Each domain needs actual content and representative test questions, not headings only. Prefer open educational resources, official datasets and public-domain facts. Include source and license manifest.

**Phase 3 — Main Brain integration:** route questions to retrieved passages and existing web tools; ground answers; add freshness and uncertainty behaviour; no separate brain or voice.

**Phase 4 — Recognition and action integration:** connect existing OCR/vision/device tools to relevant knowledge with confidence limits; only claim supported recognitions and verify actions.

**Phase 5 — Quality, performance and delivery:** unit, Robolectric, instrumentation, lint, offline/network-failure, storage/latency and device tests; build final APK only after checks pass.

Release acceptance: no regression to existing voice/UI; no duplicate systems; no false success; clear source/provenance; useful offline baseline; verified current lookup; safe memory separation; passing CI; physical-device results explicitly reported.

## 10. Change-control constraints

- Work only on `myra-original-baseline-2026-12-19`; never switch to another branch without explicit user instruction.
- Preserve Gemini Live Aoede voice and current voice pipeline.
- Keep the eight integrated styles inside one Main Brain.
- Do not add Termux Development Bridge, NetHunter, Voice Guardian(s), 3D Creator or PC shutdown/restart.
- Prefer free/open and on-device solutions; disclose unavoidable network/API costs or limitations.
- Do not change the app UI unless needed and agreed; no decorative-only knowledge dashboard.
- Do not replace working functionality or duplicate existing tools.


## 11. Implementation update — 26 December 2026

Follow-up source audit and first implementation were committed on the canonical branch after the baseline audit above:
- Added `OfflineKnowledgeBank`, a pure Kotlin local retrieval component with 25 curated starter notes spanning 25 top-level domains.
- Added the `search_offline_knowledge` Gemini function tool, native command mapping and Android executor route.
- Updated Main Brain and Gemini Live guidance: use the offline pack for stable foundational concepts; use live web research for changing, local, specialist or high-risk facts; be explicit when the starter pack has no match.
- Added unit tests for Hindi and English retrieval, empty/unknown queries, bounded results, domain coverage, Gemini tool declaration and command mapping.
- This is a functional starter layer, not completion of all 25 knowledge fields. Each field still needs deeper reviewed content, synonym coverage, source/licence metadata and broader evaluation questions before it can be called comprehensive.
- CI is required to validate compilation, unit/Robolectric tests, lint, instrumentation and APK generation. Real Moto G34 Android 15 validation remains a separate gate.
