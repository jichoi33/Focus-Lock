package com.focuslock.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.Map;

public final class SkyClockTest {
    private static Map<String, SkyClock.Site> sites;
    public static void main(String[] args) throws Exception {
        try (var reader = Files.newBufferedReader(Path.of("app/src/main/res/raw/sky_zones.txt"))) {
            sites = SkyClock.sites(reader);
        }
        for (var s : sites.values()) {
            check(Math.abs(s.latitude) <= 90 && Math.abs(s.longitude) <= 180, "bad coordinate");
        }
        check(sites.size() > 500 && sites.get("Asia/Seoul").latitude > 37, "zone table");
        // Sample both solstices at every supported site, including high latitudes.
        var available = ZoneId.getAvailableZoneIds();
        for (String zone : sites.keySet()) {
            if (!available.contains(zone)) continue;
            for (String instant : new String[]{"2026-06-21T00:00:00Z","2026-12-21T12:00:00Z"}) {
                SkyClock sky = at(instant, zone);
                check(sky.progress >= 0 && sky.progress <= 1, zone + " sky arc");
                check(sky.phase >= 0 && sky.phase <= 1, zone + " moon phase");
                check(Math.abs(sky.altitude) <= 90, zone + " sun altitude");
            }
        }
        check(!seoul("2026-06-21T05:05").day && seoul("2026-06-21T05:18").day, "summer sunrise");
        check(seoul("2026-06-21T19:50").day && !seoul("2026-06-21T20:05").day, "summer sunset");
        check(!seoul("2026-12-21T07:35").day && seoul("2026-12-21T07:50").day, "winter sunrise");
        check(seoul("2026-12-21T17:10").day && !seoul("2026-12-21T17:24").day, "winter sunset");
        check(seoul("2026-06-21T08:00").progress < .3 && seoul("2026-06-21T17:00").progress > .7, "east to west");
        check(seoul("2026-06-21T23:59").progress < seoul("2026-06-22T00:01").progress, "midnight");
        check(seoul("2026-06-21T12:30").altitude > seoul("2026-12-21T12:30").altitude + 40, "season");
        check(at("2026-06-21T22:00:00Z","Arctic/Longyearbyen").day, "midnight sun");
        check(!at("2026-12-21T11:00:00Z","Arctic/Longyearbyen").day, "polar night");
        check(at("2026-12-21T01:00:00Z","Australia/Sydney").southern, "hemisphere");
        check(at("2026-12-21T01:00:00Z","+09:00").day, "fixed offset");
        var first = at("2026-03-08T06:59:30Z","America/New_York");
        var second = at("2026-03-08T07:00:30Z","America/New_York");
        check(second.progress > first.progress && second.progress - first.progress < .003, "DST jump");
        // Independent UTC phase milestones in April and May 2024.
        phase("2024-04-08T18:21:00Z",0);
        phase("2024-04-15T19:13:00Z",.25);
        phase("2024-04-23T23:49:00Z",.5);
        phase("2024-05-01T11:27:00Z",.75);
        System.out.println("Time zones, sunrise, sunset, DST, polar conditions and lunar phases passed");
    }

    private static SkyClock seoul(String local) {
        ZoneId zone = ZoneId.of("Asia/Seoul");
        return SkyClock.at(LocalDateTime.parse(local).atZone(zone).toInstant(), zone, sites);
    }

    private static SkyClock at(String instant, String zone) {
        return SkyClock.at(Instant.parse(instant), ZoneId.of(zone), sites);
    }

    private static void phase(String time, double expected) {
        double actual = at(time, "UTC").phase;
        double error = Math.abs(actual - expected);
        check(Math.min(error, 1-error) < .002, time + " phase: " + actual);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
