package com.guilingo.catalog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class LiveCatalog {
    private static final String CHECKED_ON = "2026-11-28";
    private static final SourceView ELEPHANT = source("mct_elephant", "两江四湖·象山景区", "文化和旅游部",
            "https://sjfw.mct.gov.cn/site/dataservice/culdetails?curId=10&id=35020");
    private static final SourceView ELEPHANT_ACCESS = source("elephant_access", "象山景区免费入园及预约公告", "桂林市象山景区管理处",
            "https://www.glljsh.com/zh/post/13637.html");
    private static final SourceView JINGJIANG = source("mct_jingjiang", "独秀峰·靖江王城景区", "文化和旅游部",
            "https://sjfw.mct.gov.cn/site/dataservice/culdetails?curId=10&id=35018");
    private static final SourceView WEST_STREET = source("gxrb_west_street", "阳朔西街：熙来攘往“地球村”", "广西日报",
            "https://www.gxnews.com.cn/staticpages/20260224/newgx699ceb59-21911333.shtml");
    private static final SourceView GUIJU = source("ich_guiju", "国家级非遗代表性项目·桂剧", "中国非物质文化遗产网",
            "https://www.ihchina.cn/project_details/13228.html");
    private static final SourceView MUSEUM = source("museum_notice", "桂林博物馆参观公告", "桂林博物馆",
            "https://m.sohu.com/a/790723729_121106875/");

    private LiveCatalog() {}

    static List<PlaceView> places() {
        return List.of(
                place("place_guilin_station", "桂林站", "guilin_urban", "B0FFF9OZ7K", 110.282653, 25.261425, "mixed", 0, null, List.of("交通")),
                place("place_elephant_hill", "象鼻山", "guilin_urban", "B0GKZZ66XS", 110.294001, 25.266944, "outdoor", 90, 0, List.of("山水", "地标"), ELEPHANT, ELEPHANT_ACCESS),
                place("place_jingjiang", "靖江王城", "guilin_urban", "B0IA97SCK0", 110.297045, 25.279607, "mixed", 120, null, List.of("历史文化"), JINGJIANG),
                place("place_west_street", "阳朔西街", "yangshuo", "B0IAHC7KWH", 110.493986, 24.773869, "outdoor", 150, null, List.of("美食", "街区"), WEST_STREET),
                place("place_solitary_beauty", "独秀峰", "guilin_urban", "B0FFG28ZUA", 110.298766, 25.282973, "outdoor", 60, null, List.of("历史文化", "山水"), JINGJIANG),
                place("place_east_west_lane", "东西巷", "guilin_urban", "B0FFFV91CN", 110.299731, 25.278717, "outdoor", 60, null, List.of("历史文化", "街区")),
                place("place_yulong_river", "遇龙河", "yangshuo", "B03050V0PB", 110.433115, 24.777530, "outdoor", 120, null, List.of("山水")),
                place("place_xu_beihong_residence", "徐悲鸿故居", "yangshuo", "B030506RRZ", 110.496827, 24.777695, "indoor", 45, null, List.of("历史文化", "艺术")),
                place("place_guilin_museum", "桂林博物馆", "guilin_urban", "B0FFHNK1MQ", 110.164615, 25.245323, "indoor", 90, null, List.of("历史文化", "博物馆"), MUSEUM)
        );
    }

    static List<CultureView> cultures() {
        return List.of(
                culture("culture_elephant_hill", "landscape", "象鼻山与漓江山水",
                        "象鼻山位于漓江与桃花江交汇处，是桂林的城市地标。",
                        "从江边看去，山体和靠近水面的洞口形成一只临江饮水的大象轮廓，象鼻山由此得名。",
                        "沿江找一个能看到山体与洞口的位置。进园前核对景区当天的入口和预约要求。",
                        List.of("place_elephant_hill"), ELEPHANT, ELEPHANT_ACCESS),
                culture("culture_jingjiang", "history", "靖江王城与明代藩王",
                        "独秀峰与靖江王城位于桂林老城的同一处景区。",
                        "靖江王府始建于明代，历经多代靖江王。王府建筑与独秀峰相邻，可以在一次到访中观察山体与城墙的关系。",
                        "可一起安排王城和独秀峰。先核对景区门票范围，再决定是否登峰。",
                        List.of("place_jingjiang", "place_solitary_beauty"), JINGJIANG),
                culture("culture_west_street", "food", "阳朔西街与地方饮食",
                        "阳朔西街聚集了本地餐饮、老字号和不同风格的店铺。",
                        "老街的餐饮包括啤酒鱼等阳朔本地菜。步行穿过西街，可以一并看到旅游街区和当地经营者如何延续传统吃法。",
                        "点鱼前问清计价单位和总价。餐厅营业及费用以现场信息为准。",
                        List.of("place_west_street"), WEST_STREET),
                culture("culture_guiju", "heritage", "桂剧",
                        "桂剧是广西主要地方剧种之一，也是国家级非物质文化遗产代表性项目。",
                        "桂剧吸收了祁剧、京剧和昆曲等剧种的艺术手法，在桂林等地流传，兼重唱腔与表演。",
                        "可先通过非遗数字博物馆了解剧种。现场演出需核对当日场次和场馆。",
                        List.of(), GUIJU)
        );
    }

    private static PlaceView place(String id, String name, String region, String poi, double lng, double lat,
                                   String setting, int stay, Integer fee, List<String> tags, SourceView... notes) {
        var sources = new ArrayList<SourceView>();
        sources.add(source("amap_" + poi, name + " · 点位资料", "高德地图", "https://www.amap.com/place/" + poi));
        sources.addAll(Arrays.asList(notes));
        return new PlaceView(id, name, region, new LocationView(lng, lat), tags, setting, stay, fee, List.copyOf(sources));
    }

    private static CultureView culture(String id, String theme, String title, String summary, String story,
                                       String experience, List<String> placeIds, SourceView... sources) {
        return new CultureView(id, theme, title, summary, story, experience, null, placeIds, List.of(sources), CHECKED_ON);
    }

    private static SourceView source(String id, String title, String publisher, String url) {
        return new SourceView(id, title, publisher, url, CHECKED_ON);
    }
}
