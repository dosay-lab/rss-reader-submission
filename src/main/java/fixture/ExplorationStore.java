package fixture;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;

/** Ingest only. Call membership writes inside the existing article transaction. */
final class ExplorationStore {
    private ExplorationStore() {}
    record Membership(String genreId,String title,String basis) {}
    static void initialize(JdbcTemplate j) {
        new ResourceDatabasePopulator(new ClassPathResource("exploration-schema.sql")).execute(j.getDataSource());
        for (var g:P2FixtureRules.genres()) j.update("INSERT INTO genre(genre_id,name,selectable) VALUES(?,?,?)",g.id(),g.name(),g.selectable());
        for (var r:P2FixtureRules.relations()) j.update("INSERT INTO genre_relation(origin_genre_id,target_genre_id) VALUES(?,?)",r.from(),r.to());
    }
    static List<Membership> expected(String source,ParsedArticle a) {
        return P2FixtureRules.memberships(source,a.guid(),a.originalUrl(),a.title()).stream().sorted().map(g->new Membership(g,a.title(),P2FixtureRules.BASIS)).toList();
    }
    static List<Membership> read(JdbcTemplate j,long id) {
        return j.query("SELECT genre_id,classified_title,classification_basis FROM article_genre WHERE article_id=? ORDER BY genre_id",(rs,n)->new Membership(rs.getString(1),rs.getString(2),rs.getString(3)),id);
    }
    static void sync(JdbcTemplate j,long id,List<Membership> expected) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("P2_TX_REQUIRED");
        if (!read(j,id).equals(expected)) {
            j.update("DELETE FROM article_genre WHERE article_id=?",id);
            for (var m:expected) j.update("INSERT INTO article_genre(article_id,genre_id,classified_title,classification_basis) VALUES(?,?,?,?)",id,m.genreId(),m.title(),m.basis());
        }
        verify(j,id,expected);
    }
    static void verify(JdbcTemplate j,long id,List<Membership> expected) {
        if (!read(j,id).equals(expected)) throw new IllegalStateException("P2_MEMBERSHIP_READ_MISMATCH");
    }
}
