package fixture;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.*;
import java.util.*;
import java.io.*;
@Component
public class VerificationRunner {
 final IngestionService ingest;final ArticleRepository articles;final FetchRunRepository runs;final JdbcTemplate j;final RssParser parser;final ArticleQueryService query;final TransactionTemplate tx;
 final Logger log=LoggerFactory.getLogger(getClass());
 public VerificationRunner(IngestionService i,ArticleRepository a,FetchRunRepository r,JdbcTemplate j,RssParser p,ArticleQueryService q,TransactionTemplate tx){ingest=i;articles=a;runs=r;this.j=j;parser=p;query=q;this.tx=tx;}
 void check(String id,boolean ok){log.info("VERIFY {} {}",id,ok?"PASS":"FAIL");if(!ok)throw new IllegalStateException("VERIFICATION_FAILED:"+id);}
 public void run()throws Exception {
  check("L2-01-empty",articles.snapshot().isEmpty()&&runs.snapshot().isEmpty());
  ingest.ingest("a-initial");check("L2-02-A",articles.snapshot().size()==2);ingest.ingest("b-initial");check("L2-03-B",articles.snapshot().size()==4);
  var original=articles.snapshot();ingest.ingest("a-initial");check("L2-04-idempotent",original.equals(articles.snapshot()));
  ingest.ingest("a-updated");var updated=articles.snapshot();check("L2-05-ID",original.getFirst().get("ARTICLE_ID").equals(updated.getFirst().get("ARTICLE_ID"))&&updated.getFirst().get("TITLE").equals("A-001 updated <script>alert(1)</script>"));
  check("L2-06-others",original.subList(1,4).equals(updated.subList(1,4)));
  var beforeRuns=runs.snapshot();ingest.ingest("rollback");check("L2-08-rollback",updated.equals(articles.snapshot())&&runs.snapshot().size()==beforeRuns.size()+1&&runs.snapshot().getLast().get("OUTCOME").equals("FAILED"));
  ingest.ingest("a-empty");check("L2-09-empty-keeps",updated.equals(articles.snapshot())&&runs.snapshot().getLast().get("OUTCOME").equals("EMPTY"));
  ingest.ingest("a-invalid");check("L2-10-invalid-keeps",updated.equals(articles.snapshot())&&runs.snapshot().getLast().get("OUTCOME").equals("INVALID"));
  for(String f:List.of("doctype.xml","external-entity.xml","wrong-format.xml","deep.xml","attributes.xml")){boolean rejected=false;try(var in=getClass().getResourceAsStream("/fixtures/"+f)){try{parser.parse(in,"A");}catch(Exception e){rejected=true;log.info("XML_REJECT {} {}",f,e.getClass().getSimpleName());}}check("L2-11-"+f,rejected);}
  boolean size=false;try{parser.parse(new ByteArrayInputStream(new byte[RssParser.LIMIT+1]),"A");}catch(IllegalArgumentException e){size=true;}check("L2-11-size",size);
  ingest.ingest("conflict");check("L2-12-conflict",updated.equals(articles.snapshot())&&runs.snapshot().getLast().get("OUTCOME").equals("HELD"));
  check("L3-no-selection",query.articles(null,null,null,null).get("listState").equals("NO_SELECTION"));
  for(var ids:List.of(List.of("A"),List.of("B"),List.of("A","B"))){var r=query.articles(ids,"fixture-v1",null,null);check("L3-select-"+ids,((List<?>)r.get("items")).size()==ids.size()*2);}
  check("L3-unknown",query.articles(List.of("A","UNKNOWN"),"fixture-v1",null,null).get("unavailableSourceIds").equals(List.of("UNKNOWN")));
  check("L3-page",query.articles(List.of("A"),"fixture-v1","3000",null).get("listState").equals("PAGE_OUT_OF_RANGE"));
  for(var ids:List.of(List.of(""),List.of("!"),Collections.nCopies(33,"A"))){boolean rejected=false;try{query.articles(ids,"fixture-v1",null,null);}catch(ArticleQueryService.ApiError e){rejected=e.status==400;}check("L3-invalid-"+ids.size(),rejected);}
  boolean catalog=false;try{query.articles(List.of("A"),"old",null,null);}catch(ArticleQueryService.ApiError e){catalog=e.status==409;}check("L3-catalog",catalog);
  tx.executeWithoutResult(s->{j.update("UPDATE feed_source SET serving_allowed=FALSE WHERE source_id='B'");String v=(String)query.sources().get("catalogVersion");var answer=query.articles(List.of("A","B"),v,null,null);check("L3-unavailable",answer.get("unavailableSourceIds").equals(List.of("B"))&&((List<?>)answer.get("items")).size()==2&&!v.equals("fixture-v1"));s.setRollbackOnly();});
  boolean setup=false;try{new RssParser(){@Override javax.xml.parsers.DocumentBuilder secureBuilder()throws Exception{throw new javax.xml.parsers.ParserConfigurationException("INJECTED_SETTING_FAILURE");}}.parse(new ByteArrayInputStream("<rss version=\"2.0\"><channel/></rss>".getBytes()),"A");}catch(javax.xml.parsers.ParserConfigurationException e){setup=true;}check("L2-11-setting-failure",setup);
  log.info("VERIFY COMPLETE articles={} runs={}",articles.snapshot(),runs.snapshot());
 }
}
