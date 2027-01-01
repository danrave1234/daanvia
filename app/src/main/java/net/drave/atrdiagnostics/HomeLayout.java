package net.drave.atrdiagnostics;

/** Where things sit on the home screen right now, written by HomeActivity on every layout and read by the parts drawn over the map. */
final class HomeLayout {
    /** Landscape puts the sheet, search and turn card in a left column ending at {@code panelW} and keeps the map on the right. */
    boolean landscape; int panelW;
    /** System bars and keyboard. Turned sideways, a phone with navigation buttons has them on its left or right. */
    int left, top, right, bottom, ime;
}
