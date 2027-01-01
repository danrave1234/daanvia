import { Icon, Mark, Wordmark, type IconName } from '@/components/brand';
import { GetButton } from '@/components/get-button';
import { Clip, Film } from '@/components/media';
import { media } from '@/lib/media';
import { CONTACT, PLAY_LIVE, REPO_URL } from '@/lib/site';

type Shot = { kind: 'clip'; src: string; poster: string; alt: string } | { kind: 'image'; src: string; alt: string };

interface Feature {
  id: string;
  icon: IconName;
  eyebrow: string;
  title: string;
  body: React.ReactNode;
  points?: React.ReactNode[];
  shot: Shot;
  frame?: 'phone' | 'tft';
}

const features: Feature[] = [
  {
    id: 'offline',
    icon: 'offline',
    eyebrow: 'Offline maps',
    title: 'Download the part of the Philippines you ride',
    body: (
      <>
        Move the map so the frame covers where you ride. Daanvia shows the size in km and MB, and after one download the map,
        search, parking and directions all work without signal.
      </>
    ),
    points: [
      'Take one city, an island or the whole Philippines. Only your phone’s free space limits it, and Daanvia tells you how much it takes.',
      'Lost signal halfway? The download goes on from where it stopped.',
      <>Find your town first: 1,650 towns are built in, even before any download.</>,
      'When new map data is out, your downloaded areas update by themselves on Wi-Fi.',
      <>Settings › Downloads shows what uses space, with Free up.</>,
    ],
    shot: { kind: 'clip', src: media('/media/area.mp4'), poster: media('/media/area.webp'), alt: 'Framing a map area and seeing its size before downloading' },
    frame: 'phone',
  },
  {
    id: 'search',
    icon: 'search',
    eyebrow: 'Search',
    title: 'Every branch, named the way you say it',
    body: (
      <>
        Chains are listed by branch, with the road and town: <q>Jollibee · EDSA, Makati</q>. Type a place and its area, like{' '}
        <q>chowking guadalupe</q>, and the right branch comes first.
      </>
    ),
    points: [
      'Offline search across your downloaded area, nearest first, accents ignored.',
      'With signal it also searches OpenStreetMap (Photon) for every branch and street in the country.',
      'Places you found online stay on the phone, so you can find them again without signal.',
      <>Parking inside a place shows under it: SM City Cebu › its parking.</>,
    ],
    shot: { kind: 'clip', src: media('/media/search.mp4'), poster: media('/media/search.webp'), alt: 'Searching Jollibee and getting each branch by street and city, with parking under it' },
    frame: 'phone',
  },
  {
    id: 'route',
    icon: 'route',
    eyebrow: 'Routes on the phone',
    title: 'Turn-by-turn for a 160 cc scooter, with no signal',
    body: (
      <>
        Routes are planned on your phone by Valhalla, set for a 160 cc scooter, so they avoid expressways. A route that uses a toll
        road says so. Miss a turn and Daanvia finds a new way on its own.
      </>
    ),
    points: [
      'Spoken directions as you near each turn.',
      'A tilted follow camera that turns with the road.',
      'Arrival time on the phone, the rest screen and the bike display.',
      'Times are estimates and don’t include live traffic.',
    ],
    shot: { kind: 'clip', src: media('/media/ride.mp4'), poster: media('/media/ride.webp'), alt: 'Riding with turn-by-turn directions on a tilted map' },
    frame: 'phone',
  },
  {
    id: 'parking',
    icon: 'parking',
    eyebrow: 'Parking',
    title: 'Know where to park before you arrive',
    body: (
      <>
        The route card tells you <q>5 parking spots near arrival</q>. Tap it for the list, nearest first, with names like{' '}
        <q>Parking lot near Grace Park</q>. P pins show around your destination on the phone and on the bike display.
      </>
    ),
    points: [
      'Each lot shows if motorcycles can park, opening hours, price and who it’s for, from OpenStreetMap.',
      'With signal, Daanvia checks the lot is still on OpenStreetMap.',
      <>Saw the rate at the gate? Save it, and <q>₱20 / hour</q> shows on that pin for 30 days.</>,
    ],
    shot: { kind: 'image', src: media('/media/parking-list.webp'), alt: 'Route card listing the five parking spots near Power Plant Mall' },
    frame: 'phone',
  },
  {
    id: 'gates',
    icon: 'gate',
    eyebrow: 'Gated places',
    title: 'See gates before you go',
    body: (
      <>
        Daanvia knows tens of thousands of mapped gates. When your route may pass them, the route card says so, like{' '}
        <q>3 mapped gates may be on this route.</q> If a place is only reachable through a private road, it tells you it’s inside a
        private subdivision, so you can ride to a spot outside the gate instead.
      </>
    ),
    shot: { kind: 'image', src: media('/media/gate.webp'), alt: 'Route to Power Plant Mall with a guardhouse gate notice' },
    frame: 'phone',
  },
];

const bike: Feature[] = [
  {
    id: 'tft',
    icon: 'bike',
    eyebrow: 'On your bike display',
    title: 'Directions on your bike’s TFT',
    body: (
      <>
        Daanvia draws its own navigation screen and sends it to the bike display as video over Wi-Fi Direct: a tilted map, the next
        turn with its street and the one after it, and MIN / KM / ARRIVE. Made for QJ Motor / ATR 160 dashboards with the Android QR
        screen.
      </>
    ),
    points: [
      <>Pair once: open the Android QR screen on the bike display and tap <q>Scan your bike’s QR</q>.</>,
      <>After that it connects by itself, or tap <q>Connect bike</q> on the ride screen.</>,
      'Drawn on the phone’s GPU at the rate your bike display takes, up to 30 frames a second.',
      'Daanvia learns each bike’s screen size and shape, and remembers it.',
      'Parking pins near your destination show on the bike too.',
    ],
    shot: { kind: 'clip', src: media('/media/tft.mp4'), poster: media('/media/tft.webp'), alt: 'The navigation screen Daanvia sends to the bike display' },
    frame: 'tft',
  },
  {
    id: 'wallpaper',
    icon: 'picture',
    eyebrow: 'Wallpaper',
    title: 'Put your own picture on the dashboard',
    body: (
      <>
        Your bike, your barkada, a view from your last ride: choose any picture on your phone, and the bike display shows it instead
        of the map. When you start a ride, the next turn and your trip show over it.
      </>
    ),
    points: [
      <>
        Settings › Display › <q>What the bike shows</q>: Map, Directions only or Wallpaper. Switch any time.
      </>,
      'Drag the picture to move it, and pinch or use the slider to size it. It can fill the screen or sit in a corner.',
      'Turn the cards off for just the picture.',
      'Daanvia keeps its own copy, so it still shows after you move or delete the original. It’s never uploaded.',
    ],
    shot: { kind: 'image', src: media('/media/wallpaper.webp'), alt: 'A mountain sunset as the bike display’s wallpaper, with the next turn and the trip over it' },
    frame: 'tft',
  },
  {
    id: 'notify',
    icon: 'bell',
    eyebrow: 'Notifications on the bike',
    title: 'See who’s calling or texting without touching the phone',
    body: (
      <>
        While the bike display is on, calls and messages show on it for a few seconds as a card: the app, who it’s from and the start
        of the message, in the app’s own colour.
      </>
    ),
    points: [
      <>
        <q>Calls &amp; social</q> covers calls, texts, Messenger, WhatsApp, Viber, Telegram, Instagram, TikTok and other chat apps.{' '}
        <q>Everything</q> adds the rest, leaving out silent ones, music and downloads.
      </>,
      'Drag the card to where it fits around your gauges.',
      'Read on the phone only. Nothing is saved or sent anywhere.',
    ],
    shot: { kind: 'image', src: media('/media/notify.webp'), alt: 'A message card from Maria Santos on the bike display, beside the next turn and the trip' },
    frame: 'tft',
  },
  {
    id: 'layout',
    icon: 'layout',
    eyebrow: 'Per-bike layout',
    title: 'Move things out from under your gauges',
    body: (
      <>
        In Settings › Display › Edit layout, drag the Turn, Trip and Notification cards and the arrow where your speedometer doesn’t cover
        them, and drag a corner to resize. The bike follows along live.
      </>
    ),
    points: [
      'Don’t need something? Tap it off: the turn card, street names, trip card, arrow or speed.',
      'The preview in Settings shows every card, so you know what the bike will show before you ride.',
      <>Fit to the screen edges: set the left, top and right edges and the bike footer, so nothing is cut off.</>,
      'Text size from 100 to 140%, or the Large turns layout.',
      'Saved for each bike.',
    ],
    shot: { kind: 'clip', src: media('/media/layout.mp4'), poster: media('/media/layout.webp'), alt: 'Dragging the turn and trip cards in the bike display layout editor' },
    frame: 'tft',
  },
];

const small: { icon: IconName; title: string; body: React.ReactNode }[] = [
  {
    icon: 'phone',
    title: 'No bike display? No problem',
    body: 'Choose Phone only and Daanvia is a normal motorcycle GPS that never looks for a bike. You can add a bike display later in Settings.',
  },
  {
    icon: 'blocked',
    title: 'Road closed ahead?',
    body: 'Tap Blocked during a ride and Daanvia finds a way around. It also steers around closures we know of, like bridges under repair.',
  },
  {
    icon: 'route',
    title: 'Trips with more than one stop',
    body: 'See the whole trip’s time and distance, and when you’ll reach each stop. Add up to 20, drag them into order, and save the trip for next time.',
  },
  {
    icon: 'link',
    title: 'Connects by itself',
    body: 'With the app open, and all through a ride even with the phone in your pocket, Daanvia looks for your saved bike and connects as soon as its QR screen is waiting.',
  },
  {
    icon: 'list',
    title: 'One checklist to get ready',
    body: 'Get ready to ride lists what Android needs so directions keep going with the screen off: location, nearby devices, battery settings (with the extra steps OPPO, realme and OnePlus phones need) and your bike.',
  },
  {
    icon: 'clock',
    title: 'The bike’s clock stays right',
    body: 'When the bike display connects, Daanvia answers its checks the way Carbit Ride does, and the bike takes the phone’s time.',
  },
  {
    icon: 'moon',
    title: 'Rest the phone',
    body: 'When the bike shows directions and you haven’t touched the phone for 15 seconds, it goes to a dark screen with just the next turn, to save battery. Tap to bring the map back, or rest it any time from More › Rest phone screen.',
  },
  {
    icon: 'leaf',
    title: 'Light on your phone',
    body: 'About 15 MB to download. Pick Directions only for the bike display and the phone does about a third of the work, so it runs cooler on long rides.',
  },
  {
    icon: 'mirror',
    title: 'Mirror your screen',
    body: 'Put the whole phone screen on the bike display, for Google Maps, Waze or music. When you stop sharing, the bike goes back to Daanvia’s directions.',
  },
  {
    icon: 'locate',
    title: 'Finds you like Google Maps',
    body: 'Your last spot shows at once, then Wi-Fi, cell and GPS fixes, with a beam that turns with your phone and a circle showing how sure it is.',
  },
  {
    icon: 'tap',
    title: 'Tap a name, ride there',
    body: 'With signal the map shows shops, food and services with icons by type. Tap a name on the map and the route is ready.',
  },
  {
    icon: 'resume',
    title: 'Rides carry on',
    body: 'If your phone closes Daanvia mid-ride, opening it again picks the ride back up on its own: “Continuing your ride to …”.',
  },
  {
    icon: 'sun',
    title: 'Day and night maps',
    body: 'The map turns dark after sunset where you’re riding and light again at sunrise. Or pick Day or Night yourself.',
  },
  {
    icon: 'star',
    title: 'Saved places from Google Maps',
    body: 'Share a place from Google Maps to Daanvia, or open geo: and Maps links. Star any place to keep it.',
  },
  {
    icon: 'update',
    title: 'Updates from Google Play',
    body: 'Google Play keeps Daanvia up to date like your other apps. One payment covers every update.',
  },
];

const installSteps: React.ReactNode[] = [
  <>
    Get Daanvia from <strong>Google Play</strong>: ₱99 once, with every update included. It’s about 15 MB, so Wi-Fi is best.
  </>,
  <>
    Open Daanvia. <strong>Get ready to ride</strong> asks for location and the rest on one screen. Then frame your area and tap{' '}
    <strong>Download</strong>; after that it works without signal.
  </>,
  <>
    To pair your bike: park, close Carbit Ride, keep the <strong>Android QR screen</strong> open on the bike display, turn Wi-Fi on
    and hotspot off. Then Settings › Bike › <strong>Scan</strong>.
  </>,
];

const faqs: { q: string; a: React.ReactNode }[] = [
  {
    q: 'Does it work without mobile data?',
    a: 'Yes, inside the map areas you download: the map, search, parking, routing and the bike display all work offline. With signal you also get detailed shop and building labels and online search.',
  },
  {
    q: 'Which bikes does it work with?',
    a: 'Dashboards that pair with an Android QR screen (the Carbit / EasyConn kind), such as the QJ Motor / ATR 160. The phone part works on its own, with or without a bike.',
  },
  {
    q: 'Can I use my own picture on the bike display?',
    a: 'Yes. In Settings › Display, set What the bike shows to Wallpaper and choose a picture. You can move and resize it, and keep or remove the turn and trip cards on top.',
  },
  {
    q: 'How up to date are the maps?',
    a: 'They’re made from OpenStreetMap, which people across the Philippines keep editing. When we publish a newer map, your downloaded areas update by themselves on Wi-Fi. A new or small road can still be missing, and live traffic isn’t included.',
  },
  {
    q: 'Which phones?',
    a: 'Android 10 or newer on a 64-bit phone, which is nearly every Android phone from the last several years. There’s no iPhone version yet.',
  },
  {
    q: 'Do I need an account? What does it cost?',
    a: 'No account and no sign-in. Daanvia is ₱99 once on Google Play, and every update is included. No subscription and no ads.',
  },
  {
    q: 'Can I try it before it’s out?',
    a: (
      <>
        Daanvia is in a closed test on Google Play before launch. To join, email <a href={`mailto:${CONTACT}`}>{CONTACT}</a> with the
        Gmail address you use on your phone.
      </>
    ),
  },
  {
    q: 'What does Daanvia send off my phone?',
    a: (
      <>
        Your exact location, routes, saved places and bike pairing stay on the phone. With signal it fetches map tiles, and online
        search and fuel or food stop lookups send a position rounded to about 100 m. It also sends a diagnostics log and crash
        reports, which you can turn off. The <a href="/privacy">privacy page</a> lists everything.
      </>
    ),
  },
  {
    q: 'How do I update?',
    a: 'Google Play updates Daanvia like your other apps. Your saved places and maps stay.',
  },
  {
    q: 'Is it safe to use while riding?',
    a: 'Set your destination before you ride and pair the bike while parked. Daanvia is a navigation aid and isn’t certified for road use; always follow the road, signs and traffic rules.',
  },
];

export default function Home() {
  return (
    <>
      <a className="skip" href="#main">
        Skip to content
      </a>
      <header className="top">
        <div className="wrap top-in">
          <a href="#" aria-label="Daanvia home">
            <Wordmark />
          </a>
          <nav aria-label="Sections">
            <a href="#features">Features</a>
            <a href="#bike">Bike display</a>
            <a href="#videos">Videos</a>
            <a href="#install">Get it</a>
          </nav>
          <GetButton small />
        </div>
      </header>

      <main id="main">
        <Hero />

        <section id="features" className="wrap section" aria-labelledby="features-h">
          <p className="eyebrow">What it does</p>
          <h2 id="features-h" className="h2">
            Made for riding in the Philippines
          </h2>
          <div className="features">
            {features.map((f, i) => (
              <FeatureRow key={f.id} f={f} flip={i % 2 === 1} />
            ))}
          </div>
        </section>

        <section id="bike" className="bike-band" aria-labelledby="bike-h">
          <div className="wrap section">
            <p className="eyebrow">Bike display</p>
            <h2 id="bike-h" className="h2">
              Your dashboard becomes the navigator
            </h2>
            <div className="features">
              {bike.map((f, i) => (
                <FeatureRow key={f.id} f={f} flip={i % 2 === 1} />
              ))}
            </div>
          </div>
        </section>

        <section className="wrap section" aria-labelledby="more-h">
          <p className="eyebrow">And the small things</p>
          <h2 id="more-h" className="h2">
            Thought through for daily rides
          </h2>
          <ul className="grid-small">
            {small.map((s) => (
              <li key={s.title}>
                <span className="glyph">
                  <Icon name={s.icon} />
                </span>
                <h3>{s.title}</h3>
                <p>{s.body}</p>
              </li>
            ))}
          </ul>
          <div className="pair-shots">
            <figure>
              <img src={media(media('/media/home.webp'))} alt="Location dot with compass beam and place icons on the night map" loading="lazy" width={540} height={1200} />
              <figcaption>Night</figcaption>
            </figure>
            <figure>
              <img src={media(media('/media/day.webp'))} alt="The same map in the day theme" loading="lazy" width={540} height={1200} />
              <figcaption>Day</figcaption>
            </figure>
            <figure>
              <img src={media(media('/media/rest.webp'))} alt="Rest-phone screen showing just the next turn" loading="lazy" width={540} height={1200} />
              <figcaption>Rest the phone</figcaption>
            </figure>
          </div>
        </section>

        <section id="videos" className="wrap section" aria-labelledby="videos-h">
          <p className="eyebrow">Watch</p>
          <h2 id="videos-h" className="h2">
            See it, then set it up
          </h2>
          <div className="films">
            <figure className="film-main">
              <Film src={media(media('/media/promo.mp4'))} poster={media(media('/media/promo.webp'))} label="Daanvia in 40 seconds" />
              <figcaption>Daanvia in 40 seconds</figcaption>
            </figure>
            <figure>
              <Film src={media(media('/media/tut-area.mp4'))} poster={media(media('/media/tut-area.webp'))} label="How to download your map area" />
              <figcaption>Download your map area</figcaption>
            </figure>
            <figure>
              <Film src={media(media('/media/tut-bike.mp4'))} poster={media(media('/media/tut-bike.webp'))} label="How to pair your bike display" />
              <figcaption>Pair your bike display</figcaption>
            </figure>
          </div>
        </section>

        <section id="install" className="wrap section" aria-labelledby="install-h">
          <div className="install">
            <div>
              <p className="eyebrow">Get it</p>
              <h2 id="install-h" className="h2">
                Get Daanvia on your phone
              </h2>
              <ol className="steps">
                {installSteps.map((s, i) => (
                  <li key={i}>
                    <span className="num">{i + 1}</span>
                    <p>{s}</p>
                  </li>
                ))}
              </ol>
            </div>
            <aside className="get" aria-label="Get Daanvia">
              <Mark size={64} />
              <p className="get-title">Daanvia for Android</p>
              <GetButton />
              <p className="version">{PLAY_LIVE ? '₱99 once on Google Play' : 'Out soon on Google Play · ₱99 once'}</p>
              <p className="fine">Android 10 or newer · 64-bit phones · about 15 MB · no account</p>
            </aside>
          </div>
        </section>

        <section className="wrap section" aria-labelledby="faq-h">
          <p className="eyebrow">Questions</p>
          <h2 id="faq-h" className="h2">
            Good to know
          </h2>
          <div className="faq">
            {faqs.map((f) => (
              <details key={f.q}>
                <summary>{f.q}</summary>
                <p>{f.a}</p>
              </details>
            ))}
          </div>
        </section>
      </main>

      <footer className="foot">
        <div className="wrap foot-in">
          <div>
            <Wordmark />
            <p className="fine">Offline motorcycle navigation for the Philippines.</p>
          </div>
          <div className="credits">
            <p>
              Map data ©{' '}
              <a href="https://www.openstreetmap.org/copyright" rel="noopener">
                OpenStreetMap contributors
              </a>
              , available under the{' '}
              <a href="https://opendatacommons.org/licenses/odbl/" rel="noopener">
                Open Database License
              </a>
              . Online map tiles by{' '}
              <a href="https://openfreemap.org" rel="noopener">
                OpenFreeMap
              </a>
              ; online search by{' '}
              <a href="https://photon.komoot.io" rel="noopener">
                Photon
              </a>
              .
            </p>
            <p>
              Built with MapLibre Native (BSD-2-Clause), Valhalla and Valhalla Mobile (MIT), ZXing (Apache-2.0) and the Figtree font
              (OFL). Full notices are in the app under Settings › About.
            </p>
            <p>Daanvia is a navigation aid and isn’t certified for road use. Not affiliated with QJ Motor or Carbit.</p>
            <p>
              <a href="/privacy">Privacy</a>
              {' · '}
              <a href={REPO_URL} rel="noopener">
                Source on GitHub
              </a>
            </p>
          </div>
        </div>
      </footer>

      <div className="dock" aria-hidden={false}>
        <GetButton />
      </div>
    </>
  );
}

function Hero() {
  return (
    <section className="hero" aria-labelledby="hero-h">
      <div className="hero-bg" aria-hidden />
      <div className="wrap hero-in">
        <div className="hero-copy">
          <p className="eyebrow">Android · offline · ₱99 once on Google Play</p>
          <h1 id="hero-h">
            Ride anywhere in the Philippines. <span className="accent">No signal needed.</span>
          </h1>
          <p className="lead">
            Daanvia plans your route on the phone, finds the branch and the parking, and puts turn-by-turn directions on your QJ
            Motor / ATR 160 dashboard.
          </p>
          <div className="cta">
            <GetButton />
            <a className="btn btn-ghost" href="#videos">
              Watch the video
            </a>
          </div>
        </div>
        <div className="hero-visual">
          <div className="phone">
            <Clip src={media(media('/media/ride-demo.mp4'))} poster={media(media('/media/ride-demo.webp'))} label="Daanvia giving turn-by-turn directions (practice ride)" />
          </div>
          <div className="tft hero-tft">
            <Clip src={media(media('/media/tft.mp4'))} poster={media(media('/media/tft.webp'))} label="The same ride on the bike display" />
          </div>
        </div>
      </div>
    </section>
  );
}

function FeatureRow({ f, flip }: { f: Feature; flip: boolean }) {
  return (
    <article id={f.id} className={`feature ${flip ? 'flip' : ''} ${f.frame === 'tft' ? 'wide' : ''}`}>
      <div className="feature-copy">
        <p className="tag">
          <Icon name={f.icon} size={18} /> {f.eyebrow}
        </p>
        <h3>{f.title}</h3>
        <p className="body">{f.body}</p>
        {f.points && (
          <ul className="points">
            {f.points.map((p, i) => (
              <li key={i}>{p}</li>
            ))}
          </ul>
        )}
      </div>
      <div className={f.frame === 'tft' ? 'tft' : 'phone'}>
        {f.shot.kind === 'clip' ? (
          <Clip src={f.shot.src} poster={f.shot.poster} label={f.shot.alt} />
        ) : (
          <img src={f.shot.src} alt={f.shot.alt} loading="lazy" width={540} height={1200} />
        )}
      </div>
    </article>
  );
}
