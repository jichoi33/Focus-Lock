package com.focuslock.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import static java.lang.Math.*;

/**
 * Display-only solar and lunar ephemeris. UTC is the independent variable, so
 * changing DST cannot jump the sun or reset a phase at local midnight.
 */
final class SkyClock {
    private static final double RAD = PI / 180;
    private static final double SUNRISE = -0.833; // refraction and upper limb, degrees
    final boolean day;
    final float progress;    // from sunrise to sunset, or sunset to the next sunrise
    final float altitude;    // solar elevation, degrees
    final float phase;       // 0 new, .25 first quarter, .5 full, .75 last quarter
    final boolean southern;

    private SkyClock(boolean day, double progress, double altitude, double phase, boolean southern) {
        this.day = day;
        this.progress = (float) progress;
        this.altitude = (float) altitude;
        this.phase = (float) phase;
        this.southern = southern;
    }

    static final class Site {
        final double latitude, longitude;
        Site(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    static Map<String, Site> sites(Reader reader) throws IOException {
        Map<String, Site> sites = new HashMap<>();
        BufferedReader lines = new BufferedReader(reader);
        for (String line; (line = lines.readLine()) != null;) {
            if (line.startsWith("#") || line.isEmpty()) continue;
            String[] columns = line.split(" ");
            sites.put(columns[0], new Site(Double.parseDouble(columns[1]), Double.parseDouble(columns[2])));
        }
        return sites;
    }

    static SkyClock at(Instant instant, ZoneId zone, Map<String, Site> sites) {
        Site site = sites.get(zone.getId());
        if (site == null) {
            // A fixed UTC offset has no latitude. Use its standard meridian and an equatorial day.
            site = new Site(0, zone.getRules().getStandardOffset(instant).getTotalSeconds() / 240.0);
        }
        double days = instant.toEpochMilli() / 86400000.0 - 10957.5; // J2000.0
        double anomaly = (357.5291 + .98560028 * days) * RAD;
        double mean = (280.46646 + .98564736 * days) * RAD;
        double sun = mean + RAD * (1.9146 * sin(anomaly) + .0200 * sin(2 * anomaly)
                + .00029 * sin(3 * anomaly));
        double tilt = (23.4393 - .0000003563 * days) * RAD;
        double declination = asin(sin(tilt) * sin(sun));
        double rightAscension = atan2(cos(tilt) * sin(sun), cos(sun));
        double angle = 2 * PI * (days - floor(days)) + site.longitude * RAD + mean - rightAscension;
        angle = atan2(sin(angle), cos(angle)); // apparent noon is zero
        double latitude = site.latitude * RAD;
        double a = sin(latitude) * sin(declination);
        double b = cos(latitude) * cos(declination);
        double height = asin(clamp(a + b * cos(angle))) / RAD;
        double limit = acos(clamp((sin(SUNRISE * RAD) - a) / max(b, 1e-12)));
        boolean day = height >= SUNRISE;
        double span = day ? limit : PI - limit;
        double center = day ? angle : (angle < 0 ? angle + PI : angle - PI);
        double progress = span < 1e-7 ? .5 : .5 + .5 * center / span;
        return new SkyClock(day, min(1, max(0, progress)), height,
                moonPhase(days, anomaly, sun), site.latitude < 0);
    }

    private static double clamp(double x) { return max(-1, min(1, x)); }

    // Principal periodic terms for geocentric lunar longitude (Meeus, chapter 47).
    // Elongation gives the lit side as well as the illuminated fraction.
    private static double moonPhase(double days, double m, double sun) {
        double l = (218.31645 + 13.17639648 * days) * RAD;
        double d = (297.85019 + 12.19074912 * days) * RAD;
        double p = (134.96340 + 13.06499295 * days) * RAD;
        double f = (93.27210 + 13.22935024 * days) * RAD;
        double correction = 6.288774 * sin(p) + 1.274027 * sin(2*d-p) + .658314 * sin(2*d)
                + .213618 * sin(2*p) - .185116 * sin(m) - .114332 * sin(2*f)
                + .058793 * sin(2*d-2*p) + .057066 * sin(2*d-m-p) + .053322 * sin(2*d+p)
                + .045758 * sin(2*d-m) - .040923 * sin(m-p) - .034720 * sin(d)
                - .030383 * sin(m+p) + .015327 * sin(2*d-2*f) - .012528 * sin(2*f+p)
                + .010980 * sin(p-2*f) + .010675 * sin(4*d-p);
        double cycles = (l + RAD * correction - sun) / (2 * PI);
        return cycles - floor(cycles);
    }
}
