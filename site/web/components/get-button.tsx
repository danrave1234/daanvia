import { Icon } from '@/components/brand';
import { PLAY_LIVE, PLAY_URL } from '@/lib/site';

/** The site's one call to action: Google Play once the app is out, until then "Coming soon" pointing at the Get section. */
export function GetButton({ small }: { small?: boolean }) {
  if (PLAY_LIVE) {
    return (
      <a className={small ? 'btn btn-sm' : 'btn'} href={PLAY_URL} rel="noopener">
        {!small && <Icon name="play" size={20} />}
        {small ? 'Get it' : 'Get it on Google Play'}
      </a>
    );
  }
  return (
    <a className={small ? 'btn btn-sm' : 'btn'} href="#install">
      {!small && <Icon name="play" size={20} />}
      {small ? 'Coming soon' : 'Coming soon to Google Play'}
    </a>
  );
}
