package io.freemytv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * BMKG's forecast (Indonesia's weather service) for one kelurahan or village, every 3 hours: it sets the conditions, which
 * Open-Meteo's models often make stormier than the sky is. BMKG asks to be named as the source (Settings > About).
 */
final class Bmkg {
    private static final long SLOT = 3 * 60 * 60_000L;
    private static final double NEAR = 0.15;   // degrees, about 16 km

    private final long[] from;
    private final int[] codes;

    /** Whether this build knows an area (config bmkg_area, e.g. 31.71.03.1001): only then can BMKG be picked in Settings. */
    static boolean offered() { return !Config.BMKG_AREA.isEmpty(); }

    /** The area's code, or "" when there is none or Open-Meteo is picked. */
    static String area() { return Prefs.bmkg() ? Config.BMKG_AREA : ""; }

    static String url() { return "https://api.bmkg.go.id/publik/prakiraan-cuaca?adm4=" + area(); }

    /** Fails if the forecast is for somewhere else than lat, lon: another city was picked on the TV. */
    Bmkg(String body, double lat, double lon) throws JSONException, ParseException {
        JSONObject o = new JSONObject(body), place = o.getJSONObject("lokasi");
        if (Math.abs(place.getDouble("lat") - lat) > NEAR || Math.abs(place.getDouble("lon") - lon) > NEAR) throw new JSONException("BMKG's area is not near the city");
        JSONArray days = o.getJSONArray("data").getJSONObject(0).getJSONArray("cuaca");
        int n = 0;
        for (int i = 0; i < days.length(); i++) n += days.getJSONArray(i).length();
        from = new long[n];
        codes = new int[n];
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        n = 0;
        for (int i = 0; i < days.length(); i++) {
            for (int j = 0; j < days.getJSONArray(i).length(); j++) {
                JSONObject slot = days.getJSONArray(i).getJSONObject(j);
                from[n] = utc.parse(slot.getString("datetime")).getTime();
                codes[n++] = wmo(slot.optInt("weather", -1));
            }
        }
    }

    /** The conditions at a time, as a WMO code like Open-Meteo's; -1 when BMKG has none for it. */
    int code(long at) {
        int next = -1;
        for (int i = 0; i < from.length; i++) {
            if (at >= from[i] && at < from[i] + SLOT) return codes[i];
            if (from[i] > at && from[i] - at < SLOT && (next < 0 || from[i] < from[next])) next = i;   // slots that have begun may be left out
        }
        return next < 0 ? -1 : codes[next];
    }

    /** BMKG's own codes: 0 clear, 1 and 2 partly cloudy, 3 cloudy, 4 overcast, 5 haze, 10 smoke, 45 fog, 60 to 80 rain, 95 and 97 storms. */
    private static int wmo(int code) {
        switch (code) {
            case 0: return 0;
            case 1: case 2: return 2;
            case 3: case 4: return 3;
            case 5: case 10: case 45: return 45;
            case 60: case 61: return 61;
            case 63: return 63;
            case 65: return 65;
            case 80: return 80;
            case 95: case 97: return 95;
            default: return -1;
        }
    }
}
