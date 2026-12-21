package fixture;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** GET-only candidate adapter. No subscription or write dependency. */
@Service
public class ExplorationQueryService {
    private final JdbcTemplate j;
    private final ArticleQueryService p1;
    private final FeedSourceRepository sources;
    public ExplorationQueryService(JdbcTemplate j,ArticleQueryService p1,FeedSourceRepository sources) { this.j=j;this.p1=p1;this.sources=sources; }
    private static ArticleQueryService.ApiError unverified() { return new ArticleQueryService.ApiError(503,"EXPLORATION_UNVERIFIED"); }
    private ExplorationModel model() {
        String sourceVersion=p1.version(sources.all());
        var genres=j.query("SELECT genre_id,name,selectable FROM genre ORDER BY genre_id LIMIT ?",(rs,n)->new ExplorationModel.Genre(rs.getString(1),rs.getString(2),rs.getBoolean(3)),ExplorationModel.MAX_GENRES+1);
        var links=j.query("SELECT origin_genre_id,target_genre_id FROM genre_relation ORDER BY origin_genre_id,target_genre_id LIMIT ?",(rs,n)->new ExplorationModel.Relation(rs.getString(1),rs.getString(2)),ExplorationModel.MAX_RELATIONS+1);
        // Fixed authored catalog. Missing/extra/replaced relation or genre metadata is not a normal empty catalog.
        if (!new HashSet<>(genres.stream().map(ExplorationModel.Genre::id).toList()).equals(new HashSet<>(P2FixtureRules.genres().stream().map(ExplorationModel.Genre::id).toList())) || !new HashSet<>(links).equals(new HashSet<>(P2FixtureRules.relations()))) throw unverified();
        return new ExplorationModel(genres,links,sourceVersion);
    }
    private List<ExplorationModel.Entry> eligible() {
        // New P2 route only: selectable controls subscription, not provision.
        // The original P1 SQL/DTO and D06--09 are unchanged.
        var rows=j.queryForList("SELECT a.*,s.name AS source_name FROM article a JOIN feed_source s ON a.source_id=s.source_id WHERE s.serving_allowed=TRUE AND a.serving_allowed=TRUE AND a.identity_state='CONFIRMED' ORDER BY a.published_at DESC NULLS LAST,a.article_id ASC LIMIT ?",ExplorationModel.MAX_ARTICLES+1);
        if (rows.size()>ExplorationModel.MAX_ARTICLES) throw unverified();
        List<ExplorationModel.Entry> result=new ArrayList<>();
        Set<String> identities=new HashSet<>();
        for (var row:rows) {
            long id=((Number)row.get("ARTICLE_ID")).longValue();
            String source=(String)row.get("SOURCE_ID"), guid=(String)row.get("EXTERNAL_ID"), path=(String)row.get("ORIGINAL_URL"), title=(String)row.get("TITLE");
            if (!identities.add(source+"/"+guid)) throw unverified();
            // Re-evaluate fixed provenance; never return stale or inferred classification.
            var expected=P2FixtureRules.memberships(source,guid,path,title).stream().sorted().map(g->new ExplorationStore.Membership(g,title,P2FixtureRules.BASIS)).toList();
            var actual=j.query("SELECT genre_id,classified_title,classification_basis FROM article_genre WHERE article_id=? ORDER BY genre_id LIMIT ?",(rs,n)->new ExplorationStore.Membership(rs.getString(1),rs.getString(2),rs.getString(3)),id,ExplorationModel.MAX_GENRES+1);
            if (!actual.equals(expected)) throw unverified();
            if (expected.isEmpty()) continue;
            if (!Objects.equals(path,row.get("COMPARISON_URL"))) throw unverified();
            Map<String,Object> dto;
            try { dto=p1.articleDto(row); } catch (IllegalArgumentException e) { throw unverified(); }
            String published=(String)dto.get("publishedAt");
            result.add(new ExplorationModel.Entry(id,published==null?null:Instant.parse(published),dto,new HashSet<>(expected.stream().map(ExplorationStore.Membership::genreId).toList())));
        }
        return result;
    }
    public Map<String,Object> genres() {
        try { return model().catalog(); } catch (ExplorationModel.Problem e) { throw new ArticleQueryService.ApiError(e.status,e.code); }
    }
    public Map<String,Object> explore(String id,String version,int currentPage,int relatedPage,int size) {
        try {
            var m=model();
            // Validate requested context before reading article rows.
            m.explore(id,version,currentPage,relatedPage,size,List.of());
            return m.explore(id,version,currentPage,relatedPage,size,eligible());
        } catch (ExplorationModel.Problem e) { throw new ArticleQueryService.ApiError(e.status,e.code); }
    }
}
