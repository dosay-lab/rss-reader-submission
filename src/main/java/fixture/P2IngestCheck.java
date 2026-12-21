package fixture;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/** Fail-closed completion check for the three fixed normal P2 CLI actions only.
 * Pure checks over the parsed input and post-transaction database snapshots.
 * No writes, retry, connection, or new transaction policy. */
final class P2IngestCheck {
    private P2IngestCheck() {}
    private static final Set<String> NORMAL=Set.of("p2-a-initial","p2-b-initial","p2-a-updated");
    static boolean isNormal(String action){return action!=null&&NORMAL.contains(action);}
    static String source(String action){
        require(isNormal(action),"P2_NORMAL_ACTION_UNKNOWN");
        return action.equals("p2-b-initial")?"B":"A";
    }
    private static void require(boolean ok,String code){if(!ok)throw new IllegalStateException(code);}
    static void requireSuccess(String outcome){require("SUCCESS".equals(outcome),"P2_NORMAL_ACTION_NOT_SUCCESS");}
    private static long integer(Object value,String code){
        require(value instanceof Byte||value instanceof Short||value instanceof Integer||value instanceof Long,code);
        return ((Number)value).longValue();
    }
    private static Instant instant(Object value){
        if(value==null)return null;
        if(value instanceof OffsetDateTime t)return t.toInstant();
        if(value instanceof Instant t)return t;
        throw new IllegalStateException("P2_ARTICLE_DATE_UNVERIFIED");
    }
    private record Membership(long articleId,String genreId,String title,String basis){}
    static void verify(String action,String outcome,List<ParsedArticle> parsed,
        List<Map<String,Object>> beforeRuns,List<Map<String,Object>> afterRuns,
        List<Map<String,Object>> sourceRows,List<Map<String,Object>> articleRows,List<Map<String,Object>> membershipRows){
        requireSuccess(outcome);
        String source=source(action);
        // Exactly one newly committed run, not a previous SUCCESS or an unknown commit.
        require(afterRuns.size()==beforeRuns.size()+1&&afterRuns.subList(0,beforeRuns.size()).equals(beforeRuns),"P2_RUN_NOT_CONFIRMED");
        var run=afterRuns.getLast();
        long id=integer(run.get("RUN_ID"),"P2_RUN_NOT_CONFIRMED");
        require(id>0&&(beforeRuns.isEmpty()||id>integer(beforeRuns.getLast().get("RUN_ID"),"P2_RUN_NOT_CONFIRMED")),"P2_RUN_NOT_CONFIRMED");
        require(source.equals(run.get("SOURCE_ID"))&&"SUCCESS".equals(run.get("OUTCOME"))&&run.get("ERROR_CODE")==null,"P2_RUN_NOT_CONFIRMED");
        long inserted=integer(run.get("INSERTED_COUNT"),"P2_RUN_COUNTS"),updated=integer(run.get("UPDATED_COUNT"),"P2_RUN_COUNTS"),unchanged=integer(run.get("UNCHANGED_COUNT"),"P2_RUN_COUNTS");
        require(inserted>=0&&updated>=0&&unchanged>=0&&inserted<=2&&updated<=2&&unchanged<=2&&inserted+updated+unchanged==2,"P2_RUN_COUNTS");
        require(!action.equals("p2-a-updated")||inserted==0,"P2_UPDATE_UNEXPECTED_INSERT");
        require(sourceRows.size()==1&&source.equals(sourceRows.getFirst().get("SOURCE_ID"))&&"SUCCESS".equals(sourceRows.getFirst().get("LAST_OUTCOME")),"P2_SOURCE_OUTCOME_UNVERIFIED");
        // Independently bound the expected identity set; a partial/empty parse is not a normal success.
        require(parsed.size()==2,"P2_FIXED_INPUT_MISMATCH");
        Map<String,ParsedArticle> expected=new HashMap<>();
        for(var a:parsed){
            require(a!=null&&a.guid()!=null&&expected.putIfAbsent(a.guid(),a)==null,"P2_FIXED_INPUT_MISMATCH");
            require(!P2FixtureRules.memberships(source,a.guid(),a.originalUrl(),a.title()).isEmpty(),"P2_FIXED_INPUT_MISMATCH");
        }
        require(expected.keySet().equals(Set.of(source+"-001",source+"-002")),"P2_FIXED_INPUT_MISMATCH");
        require(articleRows.size()==2,"P2_ARTICLE_SET_MISMATCH");
        Set<String> seen=new HashSet<>();Set<Long> ids=new HashSet<>();Set<Membership> expectedMemberships=new HashSet<>();
        for(var row:articleRows){
            var guid=row.get("EXTERNAL_ID");var a=expected.get(guid);
            require(a!=null&&seen.add(a.guid())&&source.equals(row.get("SOURCE_ID")),"P2_ARTICLE_SET_MISMATCH");
            long articleId=integer(row.get("ARTICLE_ID"),"P2_ARTICLE_ID_UNVERIFIED");
            require(articleId>0&&ids.add(articleId),"P2_ARTICLE_ID_UNVERIFIED");
            require(Objects.equals(a.title(),row.get("TITLE"))&&Objects.equals(a.comparisonUrl(),row.get("COMPARISON_URL"))&&Objects.equals(a.originalUrl(),row.get("ORIGINAL_URL"))&&Objects.equals(a.publishedAt(),instant(row.get("PUBLISHED_AT")))&&"CONFIRMED".equals(row.get("IDENTITY_STATE")),"P2_ARTICLE_VALUE_MISMATCH");
            for(String genre:P2FixtureRules.memberships(source,a.guid(),a.originalUrl(),a.title()))expectedMemberships.add(new Membership(articleId,genre,a.title(),P2FixtureRules.BASIS));
        }
        require(seen.equals(expected.keySet()),"P2_ARTICLE_SET_MISMATCH");
        Set<Membership> actualMemberships=new HashSet<>();
        for(var row:membershipRows){
            long articleId=integer(row.get("ARTICLE_ID"),"P2_MEMBERSHIP_MISMATCH");
            require(ids.contains(articleId)&&actualMemberships.add(new Membership(articleId,(String)row.get("GENRE_ID"),(String)row.get("CLASSIFIED_TITLE"),(String)row.get("CLASSIFICATION_BASIS"))),"P2_MEMBERSHIP_MISMATCH");
        }
        require(actualMemberships.equals(expectedMemberships),"P2_MEMBERSHIP_MISMATCH");
    }
}
