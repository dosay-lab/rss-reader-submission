package fixture;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.*;
import org.springframework.core.io.ClassPathResource;
import java.time.*;
import org.slf4j.*;
@Component
public class IngestionRunner {
 final JdbcTemplate j;final IngestionService service;final VerificationRunner verification;
 public IngestionRunner(JdbcTemplate j,IngestionService s,VerificationRunner v){this.j=j;service=s;verification=v;}
 public void run(String action)throws Exception{
  if(action.equals("init")){new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(j.getDataSource());ExplorationStore.initialize(j);for(String id:new String[]{"A","B"})j.update("INSERT INTO feed_source(source_id,name,input_allowed,storage_allowed,serving_allowed,selectable,collection_state) VALUES(?,?,TRUE,TRUE,TRUE,TRUE,'IDLE')",id,"自作情報源"+id);}
  else if(action.equals("verify")){verification.run();}
  else if(P2IngestCheck.isNormal(action)){
   // Application owns the exclusive OS lock and no web server is running.
   var before=j.queryForList("SELECT * FROM fetch_run ORDER BY run_id");
   var result=service.ingest(action);
   // Failure has already been recorded by the service. Stop; never mask it as exit zero.
   P2IngestCheck.requireSuccess(result.outcome());
   String source=P2IngestCheck.source(action);
   P2IngestCheck.verify(action,result.outcome(),result.rows(),before,
      j.queryForList("SELECT * FROM fetch_run ORDER BY run_id"),
      j.queryForList("SELECT source_id,last_outcome FROM feed_source WHERE source_id=?",source),
      j.queryForList("SELECT * FROM article WHERE source_id=? ORDER BY article_id",source),
      j.queryForList("SELECT g.* FROM article_genre g JOIN article a ON g.article_id=a.article_id WHERE a.source_id=? ORDER BY g.article_id,g.genre_id",source));
   LoggerFactory.getLogger(getClass()).info("P2_NORMAL_ACTION_CONFIRMED action={} outcome=SUCCESS",action);
  }
  else {var result=service.ingest(action);LoggerFactory.getLogger(getClass()).info("FIXTURE_ACTION_RESULT action={} outcome={}",action,result.outcome());}
  LoggerFactory.getLogger(getClass()).info("DB_PATH={} FILE={} WRITE_DELAY={} SNAPSHOT articles={} runs={}",j.queryForObject("SELECT DATABASE_PATH()",String.class),java.nio.file.Files.isRegularFile(java.nio.file.Path.of(Application.DB+".mv.db")),j.queryForList("SELECT SETTING_NAME,SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME='WRITE_DELAY'"),j.queryForList("SELECT * FROM article ORDER BY article_id"),j.queryForList("SELECT * FROM fetch_run ORDER BY run_id"));
 }
}
