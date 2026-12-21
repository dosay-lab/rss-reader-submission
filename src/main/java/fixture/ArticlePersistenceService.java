package fixture;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.support.*;
import org.slf4j.*;
import java.time.*;
import java.util.*;
@Service
public class ArticlePersistenceService {
 final JdbcTemplate j;final ArticleRepository articles;final ArticleIdentityResolver identity;final FeedSourceRepository sources;final FetchRunRepository runs;final TransactionTemplate tx;
 static final Logger log=LoggerFactory.getLogger(ArticlePersistenceService.class);
 public ArticlePersistenceService(JdbcTemplate j,ArticleRepository a,ArticleIdentityResolver i,FeedSourceRepository s,FetchRunRepository r,TransactionTemplate tx){this.j=j;articles=a;identity=i;sources=s;runs=r;this.tx=tx;}
 public void save(String source,List<ParsedArticle> data,boolean inject){
  Map<Long,List<ExplorationStore.Membership>> p2Expected=new LinkedHashMap<>();
  tx.executeWithoutResult(status->{
   Boolean auto=j.execute((ConnectionCallback<Boolean>)c->c.getAutoCommit());boolean active=TransactionSynchronizationManager.isActualTransactionActive();
   log.info("TX BEGIN autoCommit={} active={}",auto,active);if(!Boolean.FALSE.equals(auto)||!active)throw new IllegalStateException("TX_STATE");
   TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){public void afterCommit(){log.info("TX AFTER_COMMIT");}public void afterCompletion(int s){log.info("TX AFTER_COMPLETION {}",s);}});
   if(!sources.canStore(source))throw new IllegalStateException("STORAGE_DENIED");
   var now=OffsetDateTime.now(ZoneOffset.UTC);int inserted=0,updated=0,unchanged=0;
   Set<String> input=new HashSet<>();
   for(var a:data){if(!input.add(a.guid()))throw new ArticleIdentityResolver.IdentityHold();Long id=identity.resolve(articles.candidates(source,a),a);var published=a.publishedAt()==null?null:a.publishedAt().atOffset(ZoneOffset.UTC);
    if(id==null){j.update("INSERT INTO article(source_id,external_id,comparison_url,original_url,title,published_at,first_stored_at,last_stored_at,identity_state,serving_allowed) VALUES(?,?,?,?,?,?,?,?,'CONFIRMED',TRUE)",source,a.guid(),a.comparisonUrl(),a.originalUrl(),a.title(),published,now,now);inserted++;}
    else{var old=articles.candidates(source,a).getFirst();if(Objects.equals(old.get("TITLE"),a.title())&&Objects.equals(old.get("PUBLISHED_AT"),published)){unchanged++;}else{j.update("UPDATE article SET title=?,published_at=?,last_stored_at=? WHERE article_id=?",a.title(),published,now,id);updated++;}}
    var rows=articles.candidates(source,a);if(rows.size()!=1||!a.title().equals(rows.getFirst().get("TITLE")))throw new IllegalStateException("TX_READ_MISMATCH");
    long storedId=((Number)rows.getFirst().get("ARTICLE_ID")).longValue();var membership=ExplorationStore.expected(source,a);ExplorationStore.sync(j,storedId,membership);p2Expected.put(storedId,membership);
   }
   String outcome=data.isEmpty()?"EMPTY":"SUCCESS";runs.add(source,outcome,inserted,updated,unchanged,null,now);sources.outcome(source,outcome,now,true);
   log.info("TX READ articles={} runs={}",articles.snapshot(),runs.snapshot());
   if(inject)throw new InjectedFailure();
  });
  // TransactionTemplate has returned; independent read-only TX and new checkout.
  tx.executeWithoutResult(s->{p2Expected.forEach((id,expected)->ExplorationStore.verify(j,id,expected));log.info("POST_COMMIT_READ articles={} runs={}",articles.snapshot(),runs.snapshot());});
 }
 public void failure(String source,String outcome,String code){tx.executeWithoutResult(s->{var now=OffsetDateTime.now(ZoneOffset.UTC);runs.add(source,outcome,0,0,0,code,now);sources.outcome(source,outcome,now,false);});}
 static class InjectedFailure extends RuntimeException{}
}
