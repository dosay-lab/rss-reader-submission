package fixture;

import java.util.*;

/** Explicit author-assigned memberships, only for this authored fixture revision. */
public final class P2FixtureRules {
    public static final String BASIS="self-authored-p2-v1";
    private P2FixtureRules() {}
    public static List<ExplorationModel.Genre> genres() { return List.of(
        new ExplorationModel.Genre("architecture","建築",true),
        new ExplorationModel.Genre("urban","都市計画",true),
        new ExplorationModel.Genre("public-space","公共空間",true),
        new ExplorationModel.Genre("transport","交通",true),
        new ExplorationModel.Genre("garden","庭園",true),
        new ExplorationModel.Genre("heritage","歴史",true)); }
    public static List<ExplorationModel.Relation> relations() { return List.of(
        new ExplorationModel.Relation("architecture","urban"),
        new ExplorationModel.Relation("architecture","public-space"),
        new ExplorationModel.Relation("architecture","heritage"),
        new ExplorationModel.Relation("urban","architecture"),
        new ExplorationModel.Relation("urban","transport"),
        new ExplorationModel.Relation("public-space","architecture"),
        new ExplorationModel.Relation("transport","urban")); }
    public static List<String> memberships(String source,String guid,String path,String title) {
        if (source==null || guid==null || title==null || !Objects.equals(path,"/originals/"+guid+".html")) return List.of();
        if (source.equals("A") && guid.equals("A-001") && (title.equals("木造建築の光と風を考える") || title.equals("木造建築の光と風を考える：窓と庇の工夫"))) return List.of("architecture");
        if (source.equals("A") && guid.equals("A-002") && title.equals("季節の草花を楽しむ小さな庭")) return List.of("garden");
        if (source.equals("B") && guid.equals("B-001") && title.equals("歩いて過ごせる広場と街路の計画")) return List.of("public-space","urban");
        if (source.equals("B") && guid.equals("B-002") && title.equals("地域のバス停と乗り継ぎを考える")) return List.of("transport");
        return List.of(); // No source-wide inheritance, no guess from title.
    }
}
