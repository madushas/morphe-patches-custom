package app.template.extension.ninjavpn;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NinjaFavouritesTest {

    /** Mirrors the public field read from app.ninjavpn.android.vpn.parcels.Country. */
    public static final class Country {
        public final String f;

        Country(String code) {
            this.f = code;
        }

        @Override
        public String toString() {
            return f;
        }
    }

    private static List<Object> countries(String... codes) {
        List<Object> list = new ArrayList<>();
        for (String code : codes) list.add(new Country(code));
        return list;
    }

    @Test
    public void movesFavouriteToFront() {
        List<Object> list = countries("US", "DE", "LK");
        NinjaFavourites.pinCountry(list, "lk");
        assertEquals("[LK, US, DE]", list.toString());
    }

    @Test
    public void leavesOrderWhenFavouriteIsAbsent() {
        List<Object> list = countries("US", "DE");
        NinjaFavourites.pinCountry(list, "JP");
        assertEquals("[US, DE]", list.toString());
    }

    @Test
    public void noFavouriteIsANoOp() {
        List<Object> list = countries("US", "DE");
        NinjaFavourites.pinCountry(list, "");
        NinjaFavourites.pinCountry(list, null);
        NinjaFavourites.pinCountry(null, "US");
        assertEquals("[US, DE]", list.toString());
    }

    @Test
    public void alreadyFirstListIsUntouched() {
        List<Object> list = countries("LK", "US");
        Object first = list.get(0);
        NinjaFavourites.pinCountry(list, "LK");
        assertTrue(first == list.get(0));
    }
}
