package com.guilingo.catalog;

import java.util.List;

public final class DemoData {
    private DemoData() {
    }

    private static final SourceView SOURCE = new SourceView(
            "src_demo_catalog",
            "联调样例目录",
            "桂途项目组",
            "https://github.com/kayo-limbo/GuilinGo",
            "2026-11-27"
    );

    public static boolean hasDemoSource(List<SourceView> sources) {
        return sources != null && sources.stream().anyMatch(source -> source != null && SOURCE.id().equals(source.id()));
    }

    public static List<PlaceView> places() {
        return List.of(
                place("place_guilin_station", "桂林站", "guilin_urban", 110.2894, 25.3298, List.of("交通"), "mixed", 0, 0),
                place("place_elephant_hill", "象鼻山", "guilin_urban", 110.2968, 25.2465, List.of("山水", "地标"), "outdoor", 90, 5500),
                place("place_jingjiang", "靖江王城", "guilin_urban", 110.2975, 25.2834, List.of("历史文化"), "mixed", 120, 400),
                place("place_west_street", "阳朔西街", "yangshuo", 110.4962, 24.7786, List.of("美食", "街区"), "outdoor", 150, null),
                place("place_solitary_beauty", "独秀峰", "guilin_urban", 110.2972, 25.2848, List.of("历史文化", "山水"), "outdoor", 60, null),
                place("place_east_west_lane", "东西巷", "guilin_urban", 110.2964, 25.2789, List.of("历史文化", "街区"), "outdoor", 60, 0),
                place("place_yulong_river", "遇龙河", "yangshuo", 110.456, 24.785, List.of("山水"), "outdoor", 120, null),
                place("place_xu_beihong_residence", "徐悲鸿故居", "yangshuo", 110.4968, 24.7788, List.of("历史文化"), "indoor", 45, null)
        );
    }

    public static List<CultureView> cultures() {
        return List.of(
                culture("culture_elephant_hill", "landscape", "象鼻山与漓江山水",
                        "样例简介：象鼻山是桂林城区临江的喀斯特地标。正式资料待核实。",
                        "样例故事：象鼻山因山形似大象临江饮水而得名，适合作为认识桂林山水的第一站。",
                        "沿江步行，看象鼻与倒影。开放时间和门票以景区当日公示为准。",
                        List.of("place_elephant_hill")),
                culture("culture_jingjiang", "history", "靖江王城与明代藩王",
                        "样例简介：靖江王城是桂林城区的明代藩王府遗址。正式资料待核实。",
                        "样例故事：靖江王城承载明代藩王府的城市记忆，可与独秀峰一起了解桂林古城。",
                        "参观城墙与王府格局。该时段是否开放需要单独确认。",
                        List.of("place_jingjiang", "place_solitary_beauty")),
                culture("culture_west_street", "food", "阳朔西街与地方饮食",
                        "样例简介：西街是阳朔的步行街区，啤酒鱼等饮食文化常在这里被提及。正式店铺待核实。",
                        "样例故事：西街把阳朔的市井生活和游客餐饮放在同一条街上，适合作为美食主题的到访点。",
                        "选择仍在营业的本地餐馆。样例不指定具体店铺，餐费待确认。",
                        List.of("place_west_street")),
                culture("culture_guiju", "heritage", "桂剧",
                        "样例背景：桂剧是广西地方戏曲。这里只作文化背景，未绑定可加入的展馆。",
                        "样例故事：桂剧用桂林官话演唱。只有核实到城区内的剧场或传习点后，才能加入行程。",
                        "当前没有可直接加入行程的核实地点。",
                        List.of())
        );
    }

    private static PlaceView place(String id, String name, String region, double lng, double lat, List<String> tags, String setting, int stay, Integer fee) {
        return new PlaceView(id, name, region, new LocationView(lng, lat), tags, setting, stay, fee, List.of(SOURCE));
    }

    private static CultureView culture(String id, String theme, String title, String summary, String story, String experience, List<String> placeIds) {
        return new CultureView(id, theme, title, summary, story, experience, null, placeIds, List.of(SOURCE), "2026-11-27");
    }
}
