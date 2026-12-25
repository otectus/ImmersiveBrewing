"""The Brewer's Notebook (Patchouli book immersive_brewing:brewers_notebook): structure and English text.

Every word of the book is a translation key (the book sets "i18n": true). This module is the editable source of the
structure and of the English text; tools/notebook/<locale>.py holds the other four languages, key for key.
tools/generate_book.py exports the book JSON and writes the book's keys (every key starting with "book.immersive_brewing.",
"lesson.immersive_brewing." or "notebook.immersive_brewing.read.") into the five lang files; --check verifies both.

Page kinds:
  T(text)                       a text page (patchouli:text)
  S(item, text)                 a spotlight on a registered item with text below it
  C(card, **params)             a live card (a template of the same name: a Patchouli custom component in client/guide)
  W(lesson, text)               "Watch the demonstration" (Ponder) with text below it
  O(page, text)                 "Open in the workspace" (the operational Notebook screen at one of its pages) with text
  R(recipe)                     a crafting recipe page (patchouli:crafting) for a recipe the mod ships

Text formatting is Patchouli's: $(br2) a paragraph, $(l)bold$(), $(o)italic$(), $(item)an item$(), $(thing)a term$(),
$(k:<key mapping>) the key currently bound (never a hard-coded key), $(l:<entry>)a link$(/l).
"""

NS = 'immersive_brewing'


def T(text):
    return ('text', text)


def S(item, text):
    return ('spotlight', item, text)


def C(card, **params):
    return ('card', card, params)


def W(lesson, text):
    return ('watch', lesson, text)


def O(page, text):
    return ('workspace', page, text)


def R(recipe):
    return ('crafting', recipe)


def K(name):
    return '$(k:key.immersive_brewing.workshop.%s)' % name


def L(entry, text):
    return '$(l:immersive_brewing:%s)%s$(/l)' % (entry, text)


BOOK = {
    'name': 'book.immersive_brewing.title',
    'landing_text': 'book.immersive_brewing.landing',
    'subtitle': 'book.immersive_brewing.subtitle',
    'version': 1,
    'use_resource_pack': True,
    'i18n': True,
    'dont_generate_book': True,
    'custom_book_item': 'immersive_brewing:brewers_notebook',
    'model': 'immersive_brewing:brewers_notebook',
    'show_progress': False,
    'pause_game': False,
    'use_blocky_font': False,
    'book_texture': 'patchouli:textures/gui/book_brown.png',
    'text_color': '2B2118',
    'header_color': '4A3A1E',
    'nameplate_color': 'C9A45C',
    'creative_tab': 'none',
}

BOOK_TEXT = {
    'book.immersive_brewing.title': "Brewer's Notebook",
    'book.immersive_brewing.subtitle': 'Immersive Brewing',
    'book.immersive_brewing.landing': (
        "Potions here are made by hand. The $(item)Brewer's Kettle$() brews a batch of up to six bottles, the "
        "$(item)Apothecary's Mortar$() prepares reagents, the $(item)Alembic$() purifies and reclaims, and the "
        "$(item)Apothecary Rack$() keeps exact bottles.$(br2)Start with $(l:immersive_brewing:start/first_batch)Your First "
        "Batch$(/l). The $(thing)Workspace$() chapter opens the live recipe search, favourites, journal, compatibility report "
        "and practice. Hold a potion in your other hand while opening this book to label it instead."),
}

# id: (icon, sortnum, English name, English description)
CATEGORIES = {
    'start': ('immersive_brewing:brewers_notebook', 0, 'Getting Started',
              'Your first batch, what preparing is for, and how this Notebook and its workspace work.'),
    'stations': ('immersive_brewing:brewers_kettle', 1, 'The Stations',
                 'The four stations, their parts, what they accept and what they make.'),
    'controls': ('minecraft:oak_sign', 2, 'Controls',
                 'Working at a station by mouse or keyboard alone, the camera and how to leave safely.'),
    'preparation': ('immersive_brewing:apothecary_mortar', 3, 'Preparing Reagents',
                    'The five material families, good endpoints, overworking and Prepared Reagent Kits.'),
    'brewing': ('immersive_brewing:wooden_brewing_paddle', 4, 'Brewing',
                'Routes, heat, agitation, the nine reaction families, transfers and finishing.'),
    'alembic': ('immersive_brewing:alembic', 5, 'The Alembic', 'Purification, fractions, coolant and reclamation.'),
    'storage': ('immersive_brewing:apothecary_rack', 6, 'Racks and Carriers',
                'Exact storage, reservations, labels, carriers and loadouts.'),
    'quality': ('minecraft:glistering_melon_slice', 7, 'Quality', 'The score, the grades, what quality changes and what it never changes.'),
    'cooperation': ('minecraft:player_head', 8, 'Working Together', 'Shared stations, part claims, credit and attendance.'),
    'recovery': ('immersive_brewing:recovery_batch', 9, 'Sealing and Recovery',
                 'Sealing, withdrawing, breaking a station, recovery batches and what each refusal means.'),
    'workspace': ('minecraft:writable_book', 10, 'Workspace',
                  'The live tools: recipe search, favourites, journal, compatibility report and practice.'),
    'world': ('minecraft:brewing_stand', 11, 'Stands, Automation and Mods',
              'The brewing stand modes, what automation may do and optional mod support.'),
}

FAMILIES = ['crystalline', 'fibrous', 'soft', 'brittle', 'liquid']
REACTIONS = ['generic', 'light_foam', 'dense_sediment', 'delicate_shimmer', 'magma_streaks', 'suspended_bubbles', 'dark_whorls',
             'aligning_glints', 'floating_motes']

# path: (category, icon, sortnum, English title, pages)
OUTLINE = {
    # ------------------------------------------------------------------------------------------- start
    'start/welcome': ('start', 'immersive_brewing:brewers_notebook', 0, 'Welcome', [
        T("This Notebook is a reference and a workbench. Its chapters explain every station and rule; the "
          "$(thing)Workspace$() chapter opens the live tools: the server's recipe catalog, your favourites, the journal of "
          "your batches, the compatibility report and practice.$(br2)Nothing in this book changes the world: reading never "
          "starts, seals or finishes a batch, and no page awards anything."),
        C('pinned_card'),
        T("$(l)Labels$()$(br)Hold a finished potion in your other hand and use the Notebook: the label editor opens for that "
          "potion instead of this book. The label travels with the bottle and shows on Rack shelves.$(br2)$(l)At a station$()"
          "$(br)Press " + K('read') + " in a working view to read the entry for what is in front of you. If your batch is "
          "running you choose: seal it first, or read while it keeps going."),
    ]),
    'start/first_batch': ('start', 'minecraft:potion', 1, 'Your First Batch', [
        T("A first Swiftness batch needs a $(item)Brewer's Kettle$(), a $(item)brewing paddle$(), three $(item)water "
          "bottles$(), one $(item)nether wart$(), one $(item)sugar$() and $(item)blaze powder$() for fuel. No Mortar is needed: "
          "raw reagents count as extraction 50, the ordinary potion.$(br2)Right-click the Kettle with an empty hand. The "
          "camera moves above it: the vessel in the middle, the bottle rail in front, the dose tray and book stand on one "
          "side, the paddle on the other, the burner dial and fuel at the front."),
        T("Choose an item with its hotbar key or the mouse wheel and click where it belongs: bottles on the rail, the wart "
          "and sugar on the tray, the powder in the fuel hatch, the paddle on its rest. A click places one; a batch action "
          "(shift-click, or " + K('batch') + " and a click) places the rest.$(br2)The small page on the book stand now reads "
          "$(thing)Swiftness, three servings$(), the wart then the sugar, and the fuel it takes. Ghosts show where anything "
          "missing goes."),
        T("Lift a bottle, carry it over the opening and click to tip it in. That starts exactly the batch the page shows, "
          "and nothing is used before. Pour the other two (a batch action pours them in turn).$(br2)Scroll over the burner "
          "dial until small bubbles rise. Tip in the first dose from its cup, take the paddle and stir while pieces float. "
          "When the surface calms, add the next dose. After the last one, lower the burner, rest the paddle and let it "
          "settle."),
        T("When the surface is still and ready, use the spout: it fills each reserved bottle in turn with a finished "
          "serving. Every bottle carries its grade; hover one to see its effective duration.$(br2)Next time, prepare the "
          "sugar at the Mortar first: a good preparation raises extraction above 50 and opens the way to Masterwork."),
        W('first_brew', "Watch a whole first batch, from the first bottle to the last fill."),
        C('route_card', output='minecraft:swiftness'),
    ]),
    'start/why_prepare': ('start', 'immersive_brewing:prepared_reagent_kit', 2, 'Is Preparing Required?', [
        T("No. Every recipe that accepts a raw reagent still accepts it, and a raw reagent counts as extraction 50: the "
          "ordinary potion, neither better nor worse.$(br2)Preparing at the $(item)Apothecary's Mortar$() turns one to four "
          "units into $(item)Prepared Reagent Kits$() with an extraction of their own, from 0 to 100. Good work raises it, "
          "overworking lowers it. The kit still is that reagent: a kit of sugar works only where sugar works."),
        T("Quality is $(thing)(E + 3C) / 4$(): extraction counts once, the Kettle's control three times. So brewing well "
          "matters most, and preparing well is how a careful brewer reaches the top grade.$(br2)See "
          + L('quality/score', 'Quality') + " for what the score changes."),
        W('prepared_reagents', "From the bowl to the kit to the dose cup."),
    ]),
    'start/notebook': ('start', 'minecraft:writable_book', 3, 'This Notebook', [
        T("The chapters are reference: read them anywhere. The $(thing)Workspace$() is live: it shows what this server "
          "actually supports, your favourites and your journal, and it can select or repeat a route at a station you are "
          "working at. Productive actions are always checked by the server again at the station; reading alone never "
          "stages or moves anything.$(br2)Your favourites, journal, search and filters are kept by the server for you, as "
          "before. Patchouli bookmarks are only bookmarks."),
        O('start', "Open the workspace's start page: onboarding choices and the pinned checklist."),
        T("$(l)Watch buttons$() open short demonstrations (Ponder). They play in their own little world: nothing in a "
          "demonstration is real, nothing is used, and none of it counts as a batch.$(br2)Without Ponder installed the "
          "buttons are greyed out and say why; the in-game $(l:immersive_brewing:workspace/practice)practice$(/l) is always "
          "there to try the real controls."),
    ]),
    # ------------------------------------------------------------------------------------------- stations
    'stations/kettle': ('stations', 'immersive_brewing:brewers_kettle', 0, "The Brewer's Kettle", [
        S('immersive_brewing:brewers_kettle', "Brews one to six bottles of one kind as one batch."),
        T("$(l)Parts$(): the vessel and its lid, the bottle rail (six positions), the dose tray and its cups, the burner dial "
          "and fuel hatch, the paddle rest, the spout carriage that rides along its pipe to each bottle, the book stand with "
          "the recipe page, and the by-product basket.$(br2)$(l)Accepts$(): water and potion bottles of one route, the "
          "route's reagents (raw or as kits), fuel (blaze powder), a paddle, a recovery batch of a Kettle job."),
        T("$(l)Makes$(): exactly the potion the game's brewing would make, one serving per reserved bottle, each with its "
          "grade and record. Splash and lingering versions and other containers come from the route's own steps.$(br2)"
          "The Kettle stores no water and no generic liquid: its contents are the reserved servings of one batch, owned by "
          "that batch until they are bottled."),
        R('immersive_brewing:brewers_kettle'),
        R('immersive_brewing:wooden_brewing_paddle'),
    ]),
    'stations/mortar': ('stations', 'immersive_brewing:apothecary_mortar', 1, "The Apothecary's Mortar", [
        S('immersive_brewing:apothecary_mortar', "Prepares one to four units of one reagent at a time."),
        T("$(l)Parts$(): the bowl, the pestle and the scraper on their rests, the input shelf, the dose cup on its ledge and "
          "the kit shelf.$(br2)Put up to four units of a preparable reagent in the bowl, take the pestle, press and grind "
          "until the texture is even, fold uneven spots back with the scraper, then scrape the result into the dose cup. "
          "Each unit becomes a $(item)Prepared Reagent Kit$() with the bowl's extraction."),
        T("Only reagents with a preparation profile can be prepared; others are refused at the bowl and still brew raw. "
          "The profile says which material family the reagent behaves as, how much work it needs and where its good "
          "endpoint lies. See " + L('preparation/families', 'Material Families') + "."),
        R('immersive_brewing:apothecary_mortar'),
    ]),
    'stations/alembic': ('stations', 'immersive_brewing:alembic', 2, 'The Alembic', [
        S('immersive_brewing:alembic', "Purifies potions once per line, or reclaims unwanted ones."),
        T("$(l)Parts$(): the charge stand and boiler, the mode fitting (purify or reclaim), the coolant jacket and its "
          "handwheel, the burner dial, the hood clamp, the condenser, the fraction diverter, the waste crock and the "
          "receiver.$(br2)$(l)Purification$() turns three identical potions into two better ones (or six into four). "
          "$(l)Reclamation$() turns unwanted potions into $(item)Spent Alchemical Salt$() and their glass, on its own."),
        R('immersive_brewing:alembic'),
    ]),
    'stations/rack': ('stations', 'immersive_brewing:apothecary_rack', 3, 'The Apothecary Rack', [
        S('immersive_brewing:apothecary_rack', "Six exact stacks, reservations and labels."),
        T("Each of the six positions holds one exact stack: the same potion, grade, label and record. Reservation ghosts "
          "keep a position for one kind of bottle, and short labels and grade symbols read without colour.$(br2)A "
          "$(item)Batch Carrier$() packs from the rack or restocks it at the cradle in front. With water piped in, the rack "
          "fills empty bottles in its positions (250 mB each) while idle. See " + L('storage/rack', 'Racks') + "."),
        R('immersive_brewing:apothecary_rack'),
    ]),
    # ------------------------------------------------------------------------------------------- controls
    'controls/keys': ('controls', 'minecraft:oak_sign', 0, 'Keys at a Station', [
        C('keys_card'),
        T("Every key is rebindable under Controls, and this card always shows the current binding. No action needs two "
          "keys at once.$(br2)Point at a part (or cycle with " + K('next_target') + ") and click it (or press "
          + K('activate') + "). Hold " + K('work') + " to work a held tool (or set it to toggle), and move it with the arrow "
          "keys. " + K('put_down') + " puts a tool down or returns a carried bottle. " + K('effort') + " changes the effort; "
          + K('posture') + " sweeps the bottom with the paddle."),
    ]),
    'controls/keyboard_only': ('controls', 'minecraft:stone_button', 1, 'Keyboard Only', [
        T("Every station can be worked without a mouse. " + K('next_target') + " and " + K('previous_target') + " cycle the "
          "parts, the ones the work needs now first; " + K('activate') + " uses the selected part.$(br2)With a tool in hand, "
          "hold " + K('work') + " and the tool works in steady strokes at the chosen effort; the arrow keys and "
          + K('tool_forward') + "/" + K('tool_back') + " move it. Burners and valves step with " + K('increase') + " and "
          + K('decrease') + "."),
        T("The batch action " + K('batch') + " followed by a part pours, fills, places or takes everything in turn. "
          + K('seal') + " seals the batch, " + K('withdraw') + " withdraws an untouched one, " + K('drawer') + " opens the "
          "drawer, " + K('book') + " the full recipe search, " + K('next_station') + " goes to the next station and "
          + K('practice') + " starts a practice. " + K('inspect') + " looks closer; " + K('help') + " shows every key."),
        W('access_and_controls', "Keyboard-only work, minimal cues, reduced motion and the eye-level view."),
    ]),
    'controls/camera': ('controls', 'minecraft:spyglass', 2, 'The Camera', [
        T("A working view moves the camera from your eyes to a close-up above the apparatus. Your body stays where it is, "
          "with its reach and vulnerability; the server checks every action from your eyes.$(br2)$(l)Camera styles$() "
          "(client options): $(thing)CLOSE_UP$() glides in and out, $(thing)INSTANT$() cuts, $(thing)EYE$() never moves "
          "the camera. Reduced motion makes the close-up a cut. Where there is no room for a close-up (a low ceiling, a "
          "wall behind the station) the view works from your eyes and says so; walls are never made see-through."),
        T("The camera stays on the station while the drawer, the recipe search or this Notebook is open over it, and "
          "returns to the working view when you close them.$(br2)Your health, food, armour, air and hotbar stay visible "
          "in every style."),
    ]),
    'controls/leaving': ('controls', 'minecraft:oak_door', 3, 'Leaving Safely', [
        T("Escape, the inventory key, or a movement key with empty hands leaves the working view. Leaving puts your tools "
          "down and returns anything you carry; it never seals or cancels the batch, which keeps going while you stay "
          "near.$(br2)Taking damage, dying, changing dimension, walking out of reach or disconnecting also closes the view "
          "and puts every tool down. Losing window focus releases any held key or button. Nothing resumes by itself."),
    ]),
    # ------------------------------------------------------------------------------------------- preparation
    'preparation/families': ('preparation', 'minecraft:amethyst_shard', 0, 'Material Families', [
        T("Every preparable reagent behaves as one of five families. The family decides how the bowl answers the pestle "
          "and the scraper, what a good endpoint looks like and what overworking does.$(br2)The family comes from the "
          "reagent's profile on this server, not from how the item looks: two similar-looking items can prepare "
          "differently."),
        C('family_card', family='crystalline'),
        C('family_card', family='fibrous'),
        C('family_card', family='soft'),
        C('family_card', family='brittle'),
        C('family_card', family='liquid'),
        W('preparation_materials', "The five families side by side, each to its endpoint and past it."),
    ]),
    'preparation/endpoints': ('preparation', 'minecraft:sugar', 1, 'Endpoints and Overwork', [
        T("There is no countdown in the bowl. As soon as the material is usable the dose cup accepts it, and resting the "
          "pestle is always safe.$(br2)Extraction rewards three things: reaching the reagent's $(thing)endpoint$() (its "
          "good texture window), an $(thing)even$() texture across the bowl, and $(thing)restraint$(): no fines from "
          "overworking, no clumps left on the rim."),
        T("$(l)Overworking$() looks like deterioration, not progress: crystals and flakes turn to dust, fibres shred, soft "
          "material turns to paste that creeps up the rim, liquids froth. Each costs extraction.$(br2)Folding with the "
          "scraper fixes uneven spots and brings paste back from the rim; it never undoes fines."),
    ]),
    'preparation/kits': ('preparation', 'immersive_brewing:prepared_reagent_kit', 2, 'Prepared Reagent Kits', [
        S('immersive_brewing:prepared_reagent_kit', "A prepared unit of one reagent, with its extraction."),
        T("A kit keeps the original reagent's identity and its extraction. It works in exactly the routes the raw reagent "
          "works in, and nowhere else: a kit never substitutes for a different ingredient.$(br2)Kits stack only with kits "
          "of the same reagent and the same extraction. A route that needs one unit uses one kit; the dose cup takes the "
          "best kit you staged unless you choose otherwise."),
        W('prepared_reagents', "Mortar to kit to dose cup, and extraction against brew control."),
    ]),
    # ------------------------------------------------------------------------------------------- brewing
    'brewing/routes': ('brewing', 'minecraft:book', 0, 'Choosing a Route', [
        T("Stage bottles and reagents at the Kettle and the book stand shows the batch they make: the output, servings, "
          "each dose in order, the fuel, and what is missing. If several routes fit, click the book to turn the page.$(br2)"
          "The page is a preview. Tipping the first bottle accepts exactly the page you read; if the staged supplies or "
          "the page changed since, the tip is refused and nothing is used."),
        T("The full recipe search (" + K('book') + " or a right-click on the book stand) searches every route this server "
          "supports, stages exact bottles from the Kettle, your inventory or a selected carrier, and makes the chosen route "
          "the page.$(br2)Starting from a potion you already have charges only the remaining steps: Awkward to Swiftness "
          "needs only sugar."),
        W('choosing_route', "The direct page, the full search, missing supplies, servings and starting midway."),
        O('recipes', "Open the live recipe catalog."),
    ]),
    'brewing/heat': ('brewing', 'minecraft:blaze_powder', 1, 'Heat, Agitation and Rest', [
        T("$(l)Heat$() has inertia: the flame answers the burner at once, the liquid follows slowly. Bubbles breaking at "
          "the surface show it is warm; a rolling boil is too much. Each reaction has an ideal band, and reacting inside "
          "it earns full heat control.$(br2)$(l)Agitation$() incorporates each dose; the surface shows undissolved "
          "pieces until it is done. Too much agitation troubles the reaction, which the surface shows its own way."),
        T("$(l)Rest$() is part of the work. After the last dose, lower the burner and let the surface calm: a settled "
          "surface is the signal that the batch can be bottled, not an idle moment. Every family calms at rest, so a "
          "resting batch always becomes ready.$(br2)Heat trouble and agitation trouble are separate: one mistake costs one "
          "penalty."),
        W('heat_and_settling', "Thermal inertia, useful heat, over-agitation and why resting matters."),
    ]),
    'brewing/posture': ('brewing', 'immersive_brewing:wooden_brewing_paddle', 2, 'Paddle Posture', [
        T("The paddle works near the surface by default. Hold the left button while stirring (or toggle " + K('posture')
          + ") to sweep the bottom instead.$(br2)In batches started from 1.2 on, posture matters where a family names it: "
          "heavy sediment lifts only when the bottom is swept, floating motes are drawn under at the surface, light froth "
          "settles under slow deep folds, and thick streaks fold in best from below. Other families ignore it."),
        T("Batches started before posture existed keep their original rules: posture changes nothing in them, and their "
          "cues say so.$(br2)" + K('effort') + " chooses gentle, normal or firm strokes. Effort is a pace, not a bonus: the "
          "server measures your strokes, and faster movement or a faster screen earns nothing extra."),
        W('paddle_posture', "Surface and bottom work, effort, and the keyboard's equivalent."),
    ]),
    'brewing/reactions': ('brewing', 'minecraft:fermented_spider_eye', 3, 'Reaction Families', [
        T("Every route belongs to a reaction family (built from nine core patterns, or custom server families defined "
          "in datapacks). The family decides which mistakes trouble the batch and what the surface shows, so the liquid tells "
          "you what it needs. The cards below describe the core nine, with the cue to watch and the treatment that helps.$(br2)"
          "These are readings of the real process: the family never adds a second score."),
        C('reaction_card', family='generic'),
        C('reaction_card', family='light_foam'),
        C('reaction_card', family='dense_sediment'),
        C('reaction_card', family='delicate_shimmer'),
        C('reaction_card', family='magma_streaks'),
        C('reaction_card', family='suspended_bubbles'),
        C('reaction_card', family='dark_whorls'),
        C('reaction_card', family='aligning_glints'),
        C('reaction_card', family='floating_motes'),
        W('reaction_families', "One example of every family, its cue and its treatment."),
    ]),
    'brewing/transfers': ('brewing', 'minecraft:glass_bottle', 4, 'Pouring, Dosing and Filling', [
        T("Bottles and dose cups are carried: lift, bring over the opening, tip. The tip is shown at once, but the stream "
          "flows only when the server accepts it, and a refused tip returns the bottle untouched.$(br2)Pours and fills are "
          "paced: a batch action moves the bottles one after another, each on its own schedule. Stopping a sequence "
          "leaves everything not yet moved where it was."),
        T("The spout fills only reserved bottles, each with one finished serving and exactly its metadata. A full "
          "destination pauses the fill; nothing is lost, rerolled or counted twice.$(br2)Two bottles can look alike and "
          "still be different potions: the Kettle goes by what each bottle is, never by its colour."),
        W('controlled_transfers', "Grab, align, tip, flow, stop, return and sequential filling."),
    ]),
    'brewing/finishing': ('brewing', 'minecraft:gunpowder', 5, 'Container Finishing', [
        T("Some steps change only the container: gunpowder makes a splash potion, dragon's breath a lingering one. At the "
          "Kettle these are $(thing)finishing$(): fit the modifier, close the cover and wait for the timed "
          "transformation.$(br2)Finishing is not a second quality roll. The bottles keep their quality and record, no "
          "earlier step is charged again, and no brewing reward is given again."),
        W('container_finishing', "Fitting, closing and the timed change, with nothing rerolled."),
    ]),
    # ------------------------------------------------------------------------------------------- alembic
    'alembic/purification': ('alembic', 'immersive_brewing:alembic', 0, 'Purification', [
        T("Purification takes three identical potions and makes two better ones (six make four). Fill the jacket with "
          "water, set the fitting to purify, pour the charge, close the clamp, then set the burner and the coolant.$(br2)"
          "Condensate comes in three $(thing)fractions$(): cloudy $(thing)heads$() first, the clear $(thing)heart$(), then "
          "hazy $(thing)tails$(). Move the diverter so only the heart reaches the receiver; heads and tails go to waste."),
        T("A potion line can be purified once, and purification raises quality only up to a cap; it never lowers a potion "
          "already above it. Rebrewing a purified potion keeps its line, so it can not be purified again.$(br2)Until the "
          "first drop condenses the charge can be withdrawn whole; after that, the run is committed."),
        C('server_card', topic='alembic'),
        W('purification', "Charge, coolant, heads, hearts and tails, the receiver and the cap."),
    ]),
    'alembic/fractions': ('alembic', 'minecraft:water_bucket', 1, 'Fractions and Coolant', [
        T("Each fraction looks and sounds different, not only in colour: heads drip irregularly as a cloudy haze, the "
          "heart drips clear and steady, tails come hazy and slow. Numeric readings (client option) name them too.$(br2)"
          "Coolant decides how cleanly vapour condenses: too little and the fractions blur together, too much and the run "
          "stalls. The handwheel sets the flow; the jacket shows how much water is left."),
    ]),
    'alembic/reclamation': ('alembic', 'immersive_brewing:spent_alchemical_salt', 2, 'Reclamation and Salt', [
        T("With the fitting on reclaim, the Alembic turns unwanted potions into $(item)Spent Alchemical Salt$() and their "
          "glass bottles. It needs fuel and works on its own, with nobody tending it; leaving does not stop it.$(br2)Salt has "
          "small uses: with an ink sac it makes two gray dye, and with a glass block or pane it makes the light-gray stained "
          "version. It is a by-product, not a progression step."),
        S('immersive_brewing:spent_alchemical_salt', "What reclamation leaves behind."),
        W('reclamation', "Choosing the fitting, the charge, unattended work and the outputs."),
    ]),
    # ------------------------------------------------------------------------------------------- storage
    'storage/rack': ('storage', 'immersive_brewing:apothecary_rack', 0, 'The Rack', [
        T("Place and take bottles directly at each position; a group take collects every stack matching the one you "
          "pick. A reserved position shows a translucent ghost filter and accepts only that kind of bottle; an occupied "
          "one shows the real bottle.$(br2)A position never merges unlike potions: grade, label and record must match "
          "exactly. Packing or restocking with a carrier previews every shelf before committing, flagging destination "
          "shelves and any conflict."),
        W('rack_and_carrier', "Six exact positions, reservation ghosts, labels, packing and unpacking."),
    ]),
    'storage/carrier': ('storage', 'immersive_brewing:batch_carrier', 1, 'The Batch Carrier', [
        S('immersive_brewing:batch_carrier', "Six exact stacks, a selected slot and a named loadout."),
        T("Use a carrier at the Rack's cradle: it previews and packs the rack's bottles, or restocks the rack from the "
          "carrier using the reservation ghosts. Its selected slot is what you unpack or equip; the equip key puts the "
          "selected stack in your hand.$(br2)Name a loadout to remember what the carrier is for. With Curios installed "
          "(and enabled), a carrier can also ride in the belt slot. With Immersive Tanning, binding leather makes a "
          "strapped carrier: a different look, the same capacity."),
    ]),
    'storage/labels': ('storage', 'minecraft:name_tag', 2, 'Labels and Identity', [
        T("Hold a finished potion in one hand and use the Notebook from the other: the label editor opens for exactly that "
          "potion. Labels show on Rack shelves and in tooltips.$(br2)Identity is more than a name or a colour: the potion "
          "itself, its quality and its record. Two identical-looking bottles can be different, and the Rack, the carrier "
          "and the Kettle all keep them apart."),
    ]),
    # ------------------------------------------------------------------------------------------- quality
    'quality/score': ('quality', 'minecraft:glistering_melon_slice', 0, 'The Score', [
        C('quality_card'),
        T("$(l)Extraction$() (E) comes from preparation; a raw reagent counts 50. $(l)Control$() (C) comes from the Kettle: "
          "heat, incorporation and settling. Quality is $(thing)(E + 3C) / 4$(), rounded.$(br2)Grades: $(thing)Crude$() "
          "0-34, $(thing)Standard$() 35-69, $(thing)Fine$() 70-89, $(thing)Masterwork$() 90-100. Grade symbols show on "
          "bottles and shelves, so no grade depends on colour."),
        W('quality_in_practice', "Raw against prepared input, brew control and what changes."),
    ]),
    'quality/effects': ('quality', 'minecraft:clock', 1, 'What Quality Changes', [
        T("At quality 50 a potion is exactly the ordinary one. The finite durations its effect policy lists scale from "
          "0.8x at 0 to 1.2x at 100. Drinking takes up to four ticks more or less.$(br2)Never changed: amplifiers, instant "
          "effects, infinite durations and mixed bundles such as the Turtle Master. Splash, lingering clouds and tipped "
          "arrows follow the same rules."),
        C('server_card', topic='quality'),
    ]),
    'quality/lineage': ('quality', 'minecraft:fermented_spider_eye', 2, 'Lineage and Modifiers', [
        T("Brewing a finished potion further (a modifier, a container) keeps the lower of the two scores: quality can not "
          "be washed upward by rebrewing. Only purification raises it, once per line and up to its cap.$(br2)Every bottle "
          "remembers its brewer and, after purification, its refiner. The record follows the potion into splash, lingering "
          "and tipped arrows."),
    ]),
    # ------------------------------------------------------------------------------------------- cooperation
    'cooperation/parts': ('cooperation', 'minecraft:player_head', 0, 'Sharing a Station', [
        T("Stations are shared part by part, not by person. Taking a tool or a control claims that part for a few "
          "seconds, renewed while you use it; another player can work a different part at the same time.$(br2)When two "
          "players reach for the same part, the server gives it to one of them; the other is told and nothing is lost."),
        T("Everyone who does productive work is a participant. The batch stays credited to the brewer who started it; "
          "helpers are recorded as assistants.$(br2)Reading this Notebook while someone else works never pauses or seals "
          "their batch."),
        W('cooperative_brewing', "Two players, two controls, one contested part and shared credit."),
    ]),
    'cooperation/attendance': ('cooperation', 'minecraft:compass', 1, 'Attendance', [
        T("A running batch is attended while its brewer or a participant stays within the server's participant range. When "
          "nobody does for two seconds it seals itself: the burner goes out and the tools rest.$(br2)A batch that was "
          "running when its chunk unloaded or the server stopped comes back sealed. Nothing ever progresses offline. "
          "Reclamation is the exception: it runs unattended."),
        C('server_card', topic='attendance'),
    ]),
    # ------------------------------------------------------------------------------------------- recovery
    'recovery/sealing': ('recovery', 'minecraft:oak_trapdoor', 0, 'Sealing and Withdrawing', [
        T("Close the lid (or press " + K('seal') + ") to seal a batch at any time. Sealing shuts the burner and rests the "
          "tools; nothing changes until the lid, clamp or bowl is used again, and the batch carries on exactly where it "
          "stopped.$(br2)An untouched batch can be withdrawn with everything returned: at the Kettle until the first dose "
          "is in, at the Alembic until condensation begins. After that, the work is committed."),
        W('seal_and_recover', "Leaving, sealing, breaking, carrying and reinstalling a job."),
    ]),
    'recovery/batches': ('recovery', 'immersive_brewing:recovery_batch', 1, 'Recovery Batches', [
        S('immersive_brewing:recovery_batch', "A whole job, carried."),
        T("Breaking a station with a job inside drops one Recovery Batch holding the whole job, including servings not yet "
          "bottled. Install it at an idle station of the same kind: it goes in sealed, exactly as it was.$(br2)If a mod or "
          "datapack the job needs is missing, the job is held with a reason instead of being changed or deleted, and comes "
          "back when the data does. Jobs from newer versions are kept intact."),
    ]),
    'recovery/blocked': ('recovery', 'minecraft:barrier', 2, 'Blocked Output and Vetoes', [
        T("A full receiver, tray or inventory pauses delivery and holds pending outputs in recovery instead of dropping "
          "overflow on the floor: nothing is deleted, rerolled or awarded twice. The station names the blocking slot; "
          "make room and continue.$(br2)A finished result can also be refused (vetoed) by a rule or another mod. The "
          "materials stay held with the reason shown until recovered."),
        W('blocked_output', "A full receiver and a refused result, resolved without restarting."),
    ]),
    'recovery/troubleshooting': ('recovery', 'minecraft:redstone_torch', 3, 'Troubleshooting', [
        T("$(l)\"Out of reach\" / \"Something is in the way\"$(): step closer or clear the line of sight; the server checks "
          "both.$(br2)$(l)\"Someone else is using that\"$(): another player holds that part; use another or wait.$(br2)"
          "$(l)\"The page changed\"$(): the staged supplies or the route changed before the first pour; read the page "
          "again and tip again."),
        T("$(l)\"Not usable here\"$(): the item belongs to no part of this station, or not now.$(br2)$(l)\"This server "
          "has disabled that\"$(): a server setting (brewing mode, purification, reclamation) forbids it; see "
          + L('world/stands', 'Brewing Stand Modes') + ".$(br2)$(l)\"Held: missing data\"$(): a mod or datapack the job "
          "needs is gone; the job waits safely until it returns."),
        T("$(l)A sealed batch$(): use its lid, clamp or bowl to reopen it.$(br2)$(l)Nothing happens when tipping$(): the "
          "stream only flows once the server accepts it; a refusal says why at the bottle.$(br2)For a pack author, "
          "$(thing)/immersivebrewing report$() lists exactly what this pack supports and why."),
    ]),
    # ------------------------------------------------------------------------------------------- workspace
    'workspace/recipes': ('workspace', 'minecraft:book', 0, 'Recipe Catalog', [
        C('catalog_card'),
        O('recipes', "Search every route this server supports, with servings, costs and remainders."),
        T("The catalog comes from the server, not from guesses. A traversal that stopped at a limit says so; an "
          "alternative omitted by a search is not unsupported. Contextual routes appear when their inputs are actually "
          "in the tray."),
    ]),
    'workspace/favorites': ('workspace', 'minecraft:nether_star', 1, 'Favourites', [
        C('favorites_card'),
        O('favorites', "Manage favourites: select one at a station, replace, remove."),
        T("A favourite remembers a stable route, re-resolved by the server each time you use it with what is actually "
          "staged. A route that no longer resolves is marked stale, not silently swapped.$(br2)Up to sixteen favourites; "
          "adding one more asks which to replace."),
    ]),
    'workspace/journal': ('workspace', 'minecraft:writable_book', 2, 'Journal', [
        C('journal_card'),
        O('journal', "Open the journal: inspect a batch, select its route at a station, or repeat its setup."),
        T("The journal keeps your last 32 batches with their result and why it came out that way. Inspecting works "
          "anywhere; selecting or repeating a setup needs the station you are working at, and the server checks it "
          "again."),
    ]),
    'workspace/compatibility': ('workspace', 'minecraft:spyglass', 3, 'Compatibility Report', [
        C('compatibility_card'),
        O('compatibility', "Open the full compatibility report with each recipe's status and reason."),
        T("$(l)Supported$(): brewed here with quality on its effects. $(l)Metadata only$(): brewed and graded, but its "
          "effects keep their native strength. $(l)Excluded$(): turned off by the server. $(l)Unsupported$(): the reason "
          "is given."),
    ]),
    'workspace/practice': ('workspace', 'minecraft:target', 4, 'Practice and Demonstrations', [
        T("$(l)Practice$() runs at a real, idle station of the right kind with this server's live tuning and approved "
          "assists, on your own client: it uses nothing, makes nothing and counts for nothing. Press " + K('practice')
          + " at an idle station, or start a lesson from the workspace; pending requests expire or cancel cleanly if "
          "interrupted, and finished lessons offer optional tips and a quick retry.$(br2)$(l)Demonstrations$() (the "
          "Watch buttons) only show; practice is where you try."),
        O('practice', "Open the practice lessons."),
        W('first_brew', "First brew."),
        W('access_and_controls', "Access and controls."),
    ]),
    # ------------------------------------------------------------------------------------------- world
    'world/stands': ('world', 'minecraft:brewing_stand', 0, 'Brewing Stand Modes', [
        C('server_card', topic='mode'),
        T("$(l)COEXIST$(): stands work as usual; a graded potion brewed further at a stand keeps its line but falls to "
          "quality 50 unless only the container changes.$(br2)$(l)REPLACE_COVERED$(): a stand holding only transformations "
          "the Kettle covers does not start; modifiers stay at the stand unless the server says otherwise.$(br2)"
          "$(l)DISABLED$(): no new jobs; sealed ones can still be resumed."),
        W('stand_modes', "What each mode does at a stand (the demonstration never changes this server's setting)."),
    ]),
    'world/automation': ('world', 'minecraft:hopper', 1, 'Automation', [
        T("Hoppers and pipes may insert bottles and reagents from above while a station is idle (the Mortar also from the "
          "sides), fuel from the sides at any time, and take finished, unreserved output from below. A job's materials are "
          "never reachable.$(br2)Water pipes fill empty bottles in an idle Rack. The Kettle is not a fluid tank: it stores "
          "no water and exposes no potion contents."),
        W('automation', "Idle supplies, fuel, output extraction and rack water filling."),
    ]),
    'world/mods': ('world', 'minecraft:enchanted_book', 2, 'Other Mods', [
        T("Other mods' potions brew at the Kettle when their recipes are registered with the brewing registry; each route "
          "is replayed through it before it is offered. Optional built-in support covers 35 potion-mod modules with "
          "per-mod config toggles that leave user datapacks untouched, and servers can map extra reagents in config."
          "$(br2)Curios adds a belt slot for Batch Carriers, the built-in inspection panel steps aside automatically for "
          "Jade, The One Probe and WTHIT, and sister mods add iron paddle smithing, strapped carriers and paddle enchanting."),
        C('server_card', topic='mods'),
        W('optional_integrations', "Optional mod content, shown only when it is installed."),
    ]),
}

# Live card and button strings the Java components draw (English).
CARD_TEXT = {
    'book.immersive_brewing.card.unavailable': 'This card could not be drawn; the rest of the entry still applies.',
    'book.immersive_brewing.card.live': "Live: this server's data",
    'book.immersive_brewing.card.example': 'Example: the server has not sent its data yet',
    'book.immersive_brewing.card.keys': 'Current keys',
    'book.immersive_brewing.card.quality': 'Quality on this server',
    'book.immersive_brewing.card.quality.formula': 'Q = (E + 3C) / 4',
    'book.immersive_brewing.card.quality.grades': 'Crude 0-34 · Standard 35-69 · Fine 70-89 · Masterwork 90-100',
    'book.immersive_brewing.card.quality.duration': 'Durations: x%s at 0, x%s at 100',
    'book.immersive_brewing.card.quality.drink': 'Drinking time changes: %s',
    'book.immersive_brewing.card.yes': 'yes',
    'book.immersive_brewing.card.no': 'no',
    'book.immersive_brewing.card.alembic': 'Purification on this server',
    'book.immersive_brewing.card.alembic.allowed': 'Purification allowed: %s',
    'book.immersive_brewing.card.alembic.cap': 'Improves quality up to: %s',
    'book.immersive_brewing.card.alembic.times': 'Times per potion line: %s',
    'book.immersive_brewing.card.alembic.reclaim': 'Reclamation allowed: %s',
    'book.immersive_brewing.card.attendance': 'Attendance on this server',
    'book.immersive_brewing.card.attendance.range': 'Participant range: %s blocks',
    'book.immersive_brewing.card.attendance.station': 'Station reach: %s blocks',
    'book.immersive_brewing.card.mode': "This server's brewing stand",
    'book.immersive_brewing.card.mode.modifiers': 'Modifiers move to the Kettle: %s',
    'book.immersive_brewing.card.mods': 'Installed here',
    'book.immersive_brewing.card.mods.none': 'No optional potion mods are installed.',
    'book.immersive_brewing.card.catalog': 'Catalog on this server',
    'book.immersive_brewing.card.catalog.syncing': 'Waiting for the server catalog...',
    'book.immersive_brewing.card.catalog.counts': 'Supported %s · Metadata only %s · Excluded %s · Unsupported %s',
    'book.immersive_brewing.card.catalog.arrow': 'Warning: a tipped-arrow recipe conflict is present.',
    'book.immersive_brewing.card.favorites': 'Your favourites',
    'book.immersive_brewing.card.favorites.none': 'No favourites yet. Star a route in the recipe search.',
    'book.immersive_brewing.card.favorites.count': '%s of %s',
    'book.immersive_brewing.card.journal': 'Your last batch',
    'book.immersive_brewing.card.journal.none': 'No batch recorded yet.',
    'book.immersive_brewing.card.journal.recent': 'Recent: %s batches',
    'book.immersive_brewing.card.pinned': 'Pinned checklist',
    'book.immersive_brewing.card.pinned.none': 'Nothing pinned. Pin a route from the recipe search to keep its checklist here and on screen.',
    'book.immersive_brewing.card.compatibility': 'Support report',
    'book.immersive_brewing.card.route': 'This route here',
    'book.immersive_brewing.card.route.unknown': 'This server does not offer that route, or it has not sent its catalog yet.',
    'book.immersive_brewing.card.route.supported': 'Supported: %s routes make it',
    'book.immersive_brewing.card.family': 'Family',
    'book.immersive_brewing.card.family.examples': 'On this server: %s',
    'book.immersive_brewing.card.family.examples.none': 'No reagent on this server prepares this way.',
    'book.immersive_brewing.card.reaction.cue': 'Cue:',
    'book.immersive_brewing.card.reaction.treat': 'Treatment:',
    'book.immersive_brewing.card.reaction.posture': 'Posture:',
    'book.immersive_brewing.watch': 'Watch: %s',
    'book.immersive_brewing.watch.tooltip': 'Opens the demonstration. It plays in its own little world and changes nothing.',
    'book.immersive_brewing.watch.unavailable': 'Demonstrations need Ponder (installed with Create, or on its own). Practice is always available.',
    'book.immersive_brewing.watch.missing': 'Unknown demonstration: %s',
    'book.immersive_brewing.ponder.from_notebook': "Opened from the Brewer's Notebook",
    'book.immersive_brewing.workspace': 'Open in the workspace',
    'book.immersive_brewing.workspace.tooltip': "The Notebook's live screen. Productive actions are checked again at the station.",
    'notebook.immersive_brewing.reference': 'Reference',
    'notebook.immersive_brewing.reference.tooltip': 'Back to the Notebook chapters.',
    'notebook.immersive_brewing.read.prompt': 'Your batch is running. Read the Notebook:',
    'notebook.immersive_brewing.read.seal': '[1] Seal it and read',
    'notebook.immersive_brewing.read.continue': '[2] Read while it keeps going',
    'notebook.immersive_brewing.read.cancel': '[Esc] Stay at the station',
    'notebook.immersive_brewing.read.working': 'The batch at %s is still running; your tools were put down.',
    'notebook.immersive_brewing.read.returned': 'Back at the station; nothing resumed by itself.',
}

FAMILY_TEXT = {
    'crystalline': ('Crystalline', 'Press to fracture the grains, then grind evenly. Pieces shrink and dull as they break.',
                    'Too much: bright dust (fines) settles in the bowl.'),
    'fibrous': ('Fibrous', 'Grind to shorten the strands; press does little. Fold matted strands back in from the rim.',
                'Too much: strands shred into mush; neglected: they mat at the rim.'),
    'soft': ('Soft', 'Press to compress, grind to a pulp. Fold paste back down from the rim with the scraper.',
             'Too much: paste creeps up the rim and clumps.'),
    'brittle': ('Brittle', 'Light presses break thin flakes quickly; grind gently.',
                'Too much: flakes collapse into powder very fast.'),
    'liquid': ('Liquid', 'Fold rather than press: the streaks blend as you work them.',
               'Too much: the surface froths.'),
}

REACTION_TEXT = {
    'generic': ('Generic', 'The surface shows only heat, undissolved pieces and calm.', 'Warm it, stir until dissolved, rest.', ''),
    'light_foam': ('Light Foam', 'Fine froth rises when stirring is too lively.', 'Fold gently; slowing down lets the head settle.',
                   'Slow deep folds settle froth.'),
    'dense_sediment': ('Dense Sediment', 'Heavy material settles while the liquid is still.',
                       'Broad sweeps lift it; at rest it settles out cleanly.', 'Sweep the bottom to lift it.'),
    'delicate_shimmer': ('Delicate Shimmer', 'A fragile shimmer breaks under hard stirring.', 'Patient, careful folding keeps it.', ''),
    'magma_streaks': ('Magma Streaks', 'Thick ribbons only soften once warm.', 'Warm it, then fold the streaks in.',
                      'They fold in best from below.'),
    'suspended_bubbles': ('Suspended Bubbles', 'Thrashing traps gas in the liquid.', 'Calm movement vents it; rest releases it slowly.', ''),
    'dark_whorls': ('Dark Whorls', 'Each dose leaves dark ribbons.', 'Mixing disperses them; a quiet rest clarifies them slowly.', ''),
    'aligning_glints': ('Aligning Glints', 'Grains need mixing to dissolve.',
                        'Mix until dissolved, then let the glints align at rest; stirring scatters them again.', ''),
    'floating_motes': ('Floating Motes', 'Motes stay on top of the liquid.', 'Gentle broad strokes draw them under; turbulence throws them out.',
                       'Work them at the surface.'),
}

# The demonstrations (Ponder scenes): id -> English name. The contract with client/guide/Lessons.java.
LESSONS = {
    'first_brew': 'First brew',
    'choosing_route': 'Choosing a route',
    'prepared_reagents': 'Prepared reagents',
    'preparation_materials': 'The five materials',
    'heat_and_settling': 'Heat and settling',
    'reaction_families': 'The nine reaction families',
    'paddle_posture': 'Paddle posture',
    'controlled_transfers': 'Controlled transfers',
    'container_finishing': 'Container finishing',
    'purification': 'Purification',
    'reclamation': 'Reclamation',
    'rack_and_carrier': 'Rack and carrier',
    'quality_in_practice': 'Quality in practice',
    'cooperative_brewing': 'Cooperative brewing',
    'seal_and_recover': 'Seal and recover',
    'blocked_output': 'Blocked output and vetoes',
    'stand_modes': 'Brewing stand modes',
    'automation': 'Automation',
    'optional_integrations': 'Optional integrations',
    'access_and_controls': 'Access and controls',
}

# Workspace pages a book button may open (NotebookScreen's pages).
WORKSPACE_PAGES = ['start', 'stations', 'controls', 'quality', 'recovery', 'recipes', 'reagents', 'compatibility', 'favorites',
                   'journal', 'practice']

# The demonstrations' text (Ponder): title and captions per lesson (keys immersive_brewing.ponder.<lesson>.header and
# immersive_brewing.ponder.shared.<lesson>.<n>), the topic tags and the per-lesson tags. The contract with
# client/compat/ponder/LessonScenes.java (tools/generate_book.py checks that every caption index the storyboards use exists).
PONDER_TOPICS = {
    'brewing': ('Brewing', 'The Kettle: routes, heat, agitation, transfers and finishing'),
    'preparation': ('Preparing Reagents', 'The Mortar, its five material families and prepared kits'),
    'distillation': ('The Alembic', 'Purification and reclamation'),
    'storage': ('Racks and Carriers', 'Exact storage, reservations and transport'),
    'workshop': ('The Workshop', 'Quality, cooperation, recovery, stands, automation and access'),
}

PONDER = {
    'first_brew': ('Your First Batch', [
        "Stage the supplies: three water bottles on the rail, the wart and sugar on the tray, blaze powder in the fuel hatch and a paddle on its rest.",
        "The book stand shows the batch they make. Tipping the first bottle starts exactly that batch; nothing is used before.",
        "Warm the liquid with the burner until small bubbles rise.",
        "Tip in the first dose and stir while pieces still float.",
        "When the surface calms, add the next dose and stir again.",
        "Lower the burner and let it rest: a settled surface is the signal to bottle.",
        "The spout fills each reserved bottle with one finished serving.",
        "Waits are shortened in this demonstration.",
    ]),
    'choosing_route': ('Choosing a Route', [
        "The book stand shows what the staged supplies make: output, servings, each dose and the fuel.",
        "Something missing shows as a faint ghost where it belongs.",
        "When several routes fit, turn the page. Only the page you read is accepted when the first bottle tips.",
        "If the supplies change before the first pour, the tip is refused and nothing is used.",
        "The full search finds every route on the server and makes the chosen one the page.",
        "Starting from Awkward Potions charges only the remaining step: here, just the sugar.",
    ]),
    'prepared_reagents': ('Prepared Reagents', [
        "Put up to four units of a preparable reagent in the bowl.",
        "Work the pestle until the texture is even, then scrape the result into the dose cup.",
        "Each unit becomes a Prepared Reagent Kit with the bowl's extraction score.",
        "The kit is still that reagent: it brews only where the raw reagent would.",
        "Extraction counts once in quality, the Kettle's control three times: brewing well matters most.",
    ]),
    'preparation_materials': ('The Five Materials', [
        "Crystalline: press to fracture, then grind evenly. Overworked, it turns to bright dust.",
        "Fibrous: grind to shorten the strands and fold matted ones back from the rim.",
        "Soft: press and grind to a pulp; fold paste down from the rim.",
        "Brittle: light presses break the flakes fast. Overworked, they collapse into powder.",
        "Liquid: fold rather than press. Overworked, it froths.",
        "Each reagent's family comes from its profile on the server, not from how it looks.",
    ]),
    'heat_and_settling': ('Heat and Settling', [
        "The flame answers the burner at once; the liquid warms slowly.",
        "Small bubbles breaking at the surface: the liquid is warm enough.",
        "A rolling boil is too much heat. The surface shows the trouble.",
        "Too much stirring troubles the reaction too, in its own way.",
        "Resting lets the surface settle. A settled surface is a working state, not idle time.",
    ]),
    'reaction_families': ('The Nine Reaction Families', [
        "Generic: heat, dissolve, rest. No special cue.",
        "Light foam: lively stirring raises froth; gentle folding lets it settle.",
        "Dense sediment: it settles while still; sweep the bottom to lift it.",
        "Delicate shimmer: hard stirring breaks it; fold patiently.",
        "Magma streaks: warm them first, then fold them in from below.",
        "Suspended bubbles: thrashing traps gas; calm movement vents it.",
        "Dark whorls: mixing disperses the dark ribbons each dose leaves.",
        "Aligning glints: mix until dissolved, then let them align at rest.",
        "Floating motes: draw them under with gentle broad strokes at the surface.",
        "Every family calms at rest, so a resting batch always becomes ready.",
    ]),
    'paddle_posture': ('Paddle Posture', [
        "The paddle works near the surface by default.",
        "Hold the button, or toggle posture, to sweep the bottom instead.",
        "Heavy sediment lifts only when the bottom is swept.",
        "Effort sets the pace: gentle, normal or firm. Faster movement earns nothing extra.",
        "With the keyboard, hold Work and the paddle strokes steadily on its own.",
    ]),
    'controlled_transfers': ('Controlled Transfers', [
        "Lift a bottle, carry it over the opening, and tip it.",
        "The stream flows only once the server accepts the tip.",
        "A refused tip returns the bottle untouched: nothing was poured.",
        "A batch action moves the bottles one after another, each on its own schedule.",
        "Stopping a sequence leaves every bottle not yet moved where it was.",
        "The spout fills reserved bottles in turn, one finished serving each.",
    ]),
    'container_finishing': ('Container Finishing', [
        "A finished batch can change container: gunpowder for splash, dragon's breath for lingering.",
        "Fit the modifier and close the cover.",
        "The change takes a set time. It is not a second quality roll.",
        "The bottles keep their quality and record; nothing earlier is charged again.",
    ]),
    'purification': ('Purification', [
        "Fill the jacket with water, set the fitting to purify, pour three identical potions and close the clamp.",
        "Set the burner and the coolant. Vapour condenses into the first fraction: the cloudy heads.",
        "Heads go to waste. Move the diverter to the receiver when the drops run clear.",
        "The clear heart is caught: two better potions from three.",
        "The tails come hazy: divert them to waste again.",
        "A potion line is purified once, and only up to the cap. A better potion is never lowered.",
        "The run is shortened in this demonstration.",
    ]),
    'reclamation': ('Reclamation', [
        "Set the fitting to reclaim and load unwanted potions with fuel.",
        "It works on its own: nobody needs to tend it.",
        "It leaves Spent Alchemical Salt and the glass bottles.",
        "Salt makes gray dye with an ink sac, or light-gray stained glass with glass.",
    ]),
    'rack_and_carrier': ('Rack and Carrier', [
        "Each of the six positions holds one exact stack: the same potion, grade, label and record.",
        "A reserved position shows a small ghost tag and accepts only that kind of bottle.",
        "Short labels and grade symbols read without colour.",
        "A Batch Carrier at the cradle packs the rack's bottles.",
        "Or restocks the rack from the carrier, using the reservation ghosts.",
    ]),
    'quality_in_practice': ('Quality in Practice', [
        "Quality is (E + 3C) / 4: extraction counts once, the Kettle's control three times.",
        "A raw reagent counts as extraction 50: the ordinary potion.",
        "A well-prepared kit raises extraction; careful brewing raises control.",
        "At quality 50 a potion is exactly the ordinary one. Durations scale from 0.8x to 1.2x.",
        "Amplifiers, instant effects and mixed bundles never change.",
    ]),
    'cooperative_brewing': ('Cooperative Brewing', [
        "Two brewers can share a station: one stirs, the other tends the burner.",
        "Each part is claimed by whoever uses it, for a few seconds at a time.",
        "Reaching for a part someone holds is refused, and nothing is lost.",
        "Everyone who works is a participant; the batch stays credited to the brewer who started it.",
    ]),
    'seal_and_recover': ('Seal and Recover', [
        "Close the lid to seal a batch: the burner goes out and the tools rest.",
        "Walking away seals it on its own after a moment; nothing progresses offline.",
        "Breaking the station drops a Recovery Batch with the whole job inside.",
        "Install it at an idle station of the same kind: it goes in sealed, exactly as it was.",
        "Open the lid to carry on where it stopped.",
    ]),
    'blocked_output': ('Blocked Output and Vetoes', [
        "A full receiver pauses delivery. Nothing is lost or rerolled.",
        "Make room and delivery continues.",
        "A refused result holds the materials instead of consuming them.",
        "The reason shows at the station; the batch can be recovered.",
    ]),
    'stand_modes': ('Brewing Stand Modes', [
        "COEXIST: the brewing stand works beside the Kettle.",
        "A graded potion brewed further at a stand falls to quality 50, unless only its container changes.",
        "REPLACE_COVERED: a stand holding only covered transformations does not start.",
        "DISABLED: no new jobs; sealed ones can still be resumed.",
        "This demonstration only shows the modes. It never changes the server's setting.",
    ]),
    'automation': ('Automation', [
        "Hoppers may insert bottles and reagents from above while the station is idle.",
        "Fuel goes in from the sides at any time.",
        "Finished, unreserved output can be taken from below. A job's materials are never reachable.",
        "Water piped into an idle rack fills its empty bottles, 250 mB each.",
        "The Kettle is not a tank: it stores no water and exposes no potion contents.",
    ]),
    'optional_integrations': ('Optional Integrations', [
        "Other mods' potions brew here when their recipes are registered with the brewing registry.",
        "Each route is replayed through the registry before it is offered.",
        "Support for Apothecary, Potions Potions And More Potions, PotionsMaster and RPG Potions loads only with them.",
        "The Notebook's compatibility report shows what this server supports and why.",
    ]),
    'access_and_controls': ('Access and Controls', [
        "Every station can be worked with the keyboard alone: cycle the parts, then use the selected one.",
        "Hold Work and a held tool strokes steadily; the arrow keys move it.",
        "Guidance can be minimal, guided or detailed. Minimal still shows refusals and problems.",
        "Reduced motion makes the camera cut; the eye-level style never moves it.",
        "Leaving puts your tools down. Nothing resumes by itself.",
    ]),
}
