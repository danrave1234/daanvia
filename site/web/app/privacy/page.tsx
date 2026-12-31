import type { Metadata } from 'next';
import { Wordmark } from '@/components/brand';
import { CONTACT, REPO_URL } from '@/lib/site';

export const metadata: Metadata = {
  title: 'Privacy',
  description: 'What Daanvia keeps on your phone, what it sends, and why.',
  alternates: { canonical: '/privacy' },
};

const UPDATED = '31 December 2026';

export default function Privacy() {
  return (
    <>
      <header className="top">
        <div className="wrap top-in">
          <a href="/" aria-label="Daanvia home">
            <Wordmark />
          </a>
          <nav aria-label="Sections">
            <a href="/">Home</a>
          </nav>
        </div>
      </header>
      <main id="main" className="wrap section doc">
        <p className="eyebrow">Privacy</p>
        <h1 className="h2">What Daanvia keeps, and what it sends</h1>
        <p className="fine">Updated {UPDATED}. This covers the Daanvia Android app and this website.</p>

        <h2>In short</h2>
        <p>
          Daanvia has no accounts, no ads and no tracking. Your exact location, your routes, your saved places and your bike’s pairing
          details stay on your phone. The app only goes online for the things listed below, and two of them send a rounded position.
        </p>

        <h2>What stays on your phone</h2>
        <ul>
          <li>
            <strong>Where you are and where you go.</strong> Routes are planned on the phone (Valhalla). Recent rides and saved places are
            stored in the app.
          </li>
          <li>
            <strong>Your bike.</strong> The pairing details from the bike’s QR code are kept in the app to reconnect. The QR is read on the
            phone and its link is never opened.
          </li>
          <li>
            <strong>Notifications on the bike</strong> (optional). With Android’s Notification access turned on, Daanvia reads a new call
            or message only to draw its card on your bike display: the app, who it’s from and the start of the message. It is not saved
            and not sent anywhere. So you can turn apps off, Daanvia remembers which apps have sent notifications, by name only.
          </li>
          <li>
            <strong>The camera</strong> is used only to scan the bike’s QR code. No picture is kept.
          </li>
          <li>
            <strong>Your wallpaper</strong> (optional). A picture you choose for the bike display is copied into the app and never sent
            anywhere.
          </li>
          <li>
            <strong>Voice commands</strong> (optional). The microphone is on only after you tap Listen, for one command or 10 seconds.
            Android’s on-device speech recognizer turns it into text on the phone. Daanvia doesn’t record the sound or send it anywhere.
          </li>
        </ul>

        <h2>What goes over the internet, and when</h2>
        <ul>
          <li>
            <strong>Map tiles.</strong> With signal, the online map comes from OpenFreeMap, which sees the map area being loaded, as any
            map website does. Downloaded areas need no connection.
          </li>
          <li>
            <strong>Online search.</strong> When you search with signal, the words you type and a rounded position (about 100 m) go to
            Photon by komoot, so nearby results come first.
          </li>
          <li>
            <strong>Parking, fuel and food stops.</strong> When you open a parking lot with signal, Daanvia sends that lot’s map number to
            three public servers for OpenStreetMap data (overpass-api.de, overpass.private.coffee and maps.mail.ru) to check it’s still
            there. When you look for fuel or food stops, a rounded position (about 100 m) goes to overpass-api.de.
          </li>
          <li>
            <strong>Maps and road closures.</strong> Map downloads and Daanvia’s own list of closed roads and roadworks come from Daanvia’s
            pages on GitHub. Areas you downloaded are updated from there by themselves on Wi-Fi, also while the app is closed. The app
            only downloads; it doesn’t say where you are. App updates come from Google Play.
          </li>
          <li>
            <strong>Google Maps</strong>, only if you tap the option to search there: your search opens in Google Maps. If a Google Maps
            link you share to Daanvia doesn’t include the place’s coordinates, Daanvia opens that link with Google to find them.
          </li>
          <li>
            <strong>Diagnostics</strong> (turn it off in Settings › Help › Send diagnostics to the developer). Every few minutes the app
            sends its connection and ride log, and a report if it crashes, with the app version, the phone model, the Android version and
            a random id made for this install. Each line is cleaned before it leaves the phone: it never includes where you are or where you’re going,
            passwords or device addresses. The log is stored on Cloudflare, used only to fix problems, and deleted after 30 days.
          </li>
          <li>
            <strong>The QR code scanner</strong> is Google’s ML Kit. It reads the code on the phone and doesn’t send the picture, but Google
            may receive details about the phone and the app, how well the scanner ran, and a random id for this install, for Google’s own
            diagnostics.
          </li>
          <li>
            <strong>Share navigation report</strong> sends nothing by itself. It opens Android’s share sheet and you choose where it goes.
            Locations, destinations and pairing details are left out of it.
          </li>
        </ul>

        <h2>Permissions</h2>
        <ul>
          <li>
            <strong>Location</strong>: turn-by-turn directions and the map. Not sent anywhere except the rounded positions above.
          </li>
          <li>
            <strong>Nearby devices</strong>: finding your bike’s Wi-Fi Direct connection.
          </li>
          <li>
            <strong>Notifications</strong>: the ride’s Reconnect and Exit controls on your lock screen.
          </li>
          <li>
            <strong>Notification access</strong> (optional): the cards on the bike display, as described above.
          </li>
          <li>
            <strong>Camera</strong>: scanning the bike’s QR code.
          </li>
          <li>
            <strong>Microphone</strong> (optional): voice commands, as described above.
          </li>
        </ul>

        <h2>This website</h2>
        <p>
          The site has no cookies, analytics or trackers. It is hosted on Vercel, which keeps the usual short-lived server logs.
        </p>

        <h2>Questions</h2>
        <p>
          Email <a href={`mailto:${CONTACT}`}>{CONTACT}</a> or open an issue on{' '}
          <a href={`${REPO_URL}/issues`} rel="noopener">
            GitHub
          </a>
          . Daanvia is not affiliated with QJ Motor or Carbit.
        </p>
      </main>
      <footer className="foot">
        <div className="wrap foot-in">
          <div>
            <Wordmark />
            <p className="fine">Offline motorcycle navigation for the Philippines.</p>
          </div>
        </div>
      </footer>
    </>
  );
}
