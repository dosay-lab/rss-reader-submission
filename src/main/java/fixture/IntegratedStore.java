package fixture;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static fixture.RealStoreModel.*;
import static fixture.IntegratedAuthority.Action;

/** D-059 DB is independent of every previous DB. Receipt, exclusions and classifications share the article TX. */
final class IntegratedStore {
 private static final String MARKER="D062_LEVEL02_MANUAL_V1";
 private IntegratedStore(){}
 private static Path path(IntegratedAuthority.Context ctx)throws Exception{
  Path root=ManualXmlInput.root();
  for(String name:List.of("data","real-data","manual-data","manual-demo-data"))require(!Files.exists(root.resolve(name),LinkOption.NOFOLLOW_LINKS),"INTEGRATED_FOREIGN_DB_STOP");
  return root.resolve(ctx.demo?"integrated-demo-data":"integrated-data");
 }
 static void initialize(IntegratedAuthority.Context ctx)throws Exception{
  ctx.requireAction(Action.INIT);Path dir=path(ctx);Files.createDirectory(dir);
  try(var ch=FileChannel.open(dir.resolve("integrated.lock"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var lock=ch.tryLock()){
   require(lock!=null,"INTEGRATED_DB_IN_USE");
   try(Connection c=RealJdbcStore.open(dir,false,true)){
    String sql;try(InputStream in=IntegratedStore.class.getResourceAsStream("/real-storage-schema.sql")){require(in!=null,"REAL_SCHEMA_MISSING");sql=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
    sql+=";CREATE TABLE integrated_meta(schema_id VARCHAR(64) PRIMARY KEY,input_kind VARCHAR(32) NOT NULL);"+
     "CREATE TABLE manual_import_receipt(run_id BIGINT PRIMARY KEY REFERENCES fetch_run(run_id),source_id VARCHAR(64) NOT NULL,origin_url VARCHAR(500) NOT NULL,obtained_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,input_sha256 CHAR(64) NOT NULL,input_kind VARCHAR(32) NOT NULL,scope_sha VARCHAR(180) NOT NULL,total_count INT NOT NULL,excluded_count INT NOT NULL,operation_kind VARCHAR(32) NOT NULL);"+
     "CREATE TABLE manual_exclusion(run_id BIGINT REFERENCES fetch_run(run_id),candidate_sha CHAR(64),reason VARCHAR(200) NOT NULL,PRIMARY KEY(run_id,candidate_sha));"+
     "CREATE TABLE genre(genre_id VARCHAR(64) PRIMARY KEY,name VARCHAR(100) NOT NULL,selectable BOOLEAN NOT NULL);"+
     "CREATE TABLE genre_relation(origin_genre_id VARCHAR(64) REFERENCES genre(genre_id),target_genre_id VARCHAR(64) REFERENCES genre(genre_id),PRIMARY KEY(origin_genre_id,target_genre_id));"+
     "CREATE TABLE article_genre(article_id BIGINT REFERENCES article(article_id),genre_id VARCHAR(64) REFERENCES genre(genre_id),candidate_sha CHAR(64) NOT NULL,scope_sha VARCHAR(180) NOT NULL,classification_basis VARCHAR(100) NOT NULL,PRIMARY KEY(article_id,genre_id));"+
     "CREATE TABLE manual_serve_review(article_id BIGINT PRIMARY KEY REFERENCES article(article_id),candidate_sha CHAR(64) NOT NULL,scope_sha VARCHAR(180) NOT NULL,reviewed_at TIMESTAMP(9) WITH TIME ZONE NOT NULL);"+
     "CREATE TABLE manual_url_mapping(article_id BIGINT PRIMARY KEY REFERENCES article(article_id),original_url VARCHAR(500) NOT NULL,mapped_url VARCHAR(500) NOT NULL,input_sha CHAR(64) NOT NULL,map_sha CHAR(64) NOT NULL,evidence_url VARCHAR(500) NOT NULL,checked_at TIMESTAMP(9) WITH TIME ZONE NOT NULL);";
    for(String s:sql.replaceAll("(?m)^--.*$","").split(";"))if(!s.isBlank())try(Statement st=c.createStatement()){st.setQueryTimeout(2);st.execute(s);}
    c.setAutoCommit(false);boolean committing=false;
    try{
     RealJdbcStore.execute(c,"INSERT INTO real_store_meta VALUES(?)",RealJdbcStore.SCHEMA_ID);
     RealJdbcStore.execute(c,"INSERT INTO integrated_meta VALUES(?,?)",MARKER,ctx.receipt().kind());
     for(var s:RealSourceCatalog.all())RealJdbcStore.execute(c,"INSERT INTO feed_source(source_id,name,input_allowed,storage_allowed,serving_allowed,selectable,collection_state) VALUES(?,?,FALSE,FALSE,FALSE,FALSE,'NOT_FETCHED')",s.id(),s.name());
     for(var g:IntegratedExploration.genres())RealJdbcStore.execute(c,"INSERT INTO genre VALUES(?,?,?)",g.id(),g.name(),g.selectable());
     for(var r:IntegratedExploration.relations())RealJdbcStore.execute(c,"INSERT INTO genre_relation VALUES(?,?)",r.from(),r.to());
     verifySnapshot(RealJdbcStore.read(c));ctx.requireAction(Action.INIT);committing=true;c.commit();
    }catch(Exception e){if(committing)throw new IllegalStateException("INTEGRATED_INIT_COMMIT_UNKNOWN_STOP",e);try{c.rollback();}catch(Exception uncertain){throw new IllegalStateException("INTEGRATED_INIT_ROLLBACK_UNKNOWN_STOP",uncertain);}throw e;}
   }
  }
 }
 static Session session(IntegratedAuthority.Context ctx,Action action)throws Exception{
  require(Set.of(Action.IMPORT,Action.REVIEW,Action.VIEW).contains(action),"INTEGRATED_SESSION_ACTION");ctx.requireAction(action);Path d=path(ctx);
  require(Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)&&d.toRealPath().equals(d),"INTEGRATED_DB_NOT_INITIALIZED");Path db=d.resolve("realrssdb.mv.db");require(Files.isRegularFile(db,LinkOption.NOFOLLOW_LINKS)&&db.toRealPath().equals(db),"INTEGRATED_DB_NOT_INITIALIZED");
  FileChannel ch=FileChannel.open(d.resolve("integrated.lock"),StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
  try{FileLock l=ch.tryLock();require(l!=null,"INTEGRATED_DB_IN_USE");return new Session(d,ch,l,ctx,action);}catch(Exception e){ch.close();throw e;}
 }
 record Selection(RealFeedParser.Preview accepted,Map<String,String> excluded,int total){Selection{excluded=Map.copyOf(excluded);}}
 static Selection select(IntegratedAuthority.Context ctx,RealFeedParser.Preview parsed,RealAuthority.Bundle authority,Instant now)throws Exception{
  var source=RealAuthority.current(authority,ctx.source,now);List<RealFeedParser.Candidate> accepted=new ArrayList<>();Map<String,String> excluded=new LinkedHashMap<>();
  for(var candidate:parsed.candidates()){
   var rule=authority.item(RealAuthority.Use.STORE,candidate);
   require(rule!=null,"INTEGRATED_ITEM_UNREVIEWED_STOP");RealAuthority.fresh(rule.checked(),rule.until(),now);
   require(rule.version().equals(source.policy().version())&&!rule.checked().isBefore(source.policy().checkedAt()),"INTEGRATED_ITEM_UNREVIEWED_STOP");
   if(rule.decision()==RealAuthority.Decision.ALLOW){ctx.memberships(candidate);accepted.add(candidate);}
   else if(rule.decision()==RealAuthority.Decision.DENY)excluded.put(IntegratedAuthority.key(candidate),rule.reference());
   else throw new IllegalStateException("INTEGRATED_ITEM_UNREVIEWED_STOP");
  }
  require(!accepted.isEmpty()||parsed.candidates().isEmpty(),"INTEGRATED_NO_APPROVED_ITEMS_STOP");
  return new Selection(parsed.selecting(accepted),excluded,parsed.candidates().size());
 }
 static final class Session implements AutoCloseable,RealStorageService.Port {
  final IntegratedAuthority.Context ctx;private final Path dir;private final FileChannel channel;private final FileLock lock;private final Action action;private boolean closed;private Selection selection;
  Session(Path d,FileChannel c,FileLock l,IntegratedAuthority.Context x,Action a){dir=d;channel=c;lock=l;ctx=x;action=a;}
  private void check()throws Exception{require(!closed&&lock.isValid(),"INTEGRATED_LOCK_LOST");ctx.requireAction(action);}
  private Connection connection(boolean readOnly)throws Exception{
   check();Connection c=RealJdbcStore.open(dir,readOnly,false);
   try{RealJdbcStore.marker(c);try(Statement st=c.createStatement()){st.setQueryTimeout(2);try(ResultSet rs=st.executeQuery("SELECT schema_id,input_kind FROM integrated_meta")){require(rs.next()&&MARKER.equals(rs.getString(1))&&ctx.receipt().kind().equals(rs.getString(2))&&!rs.next(),"INTEGRATED_DB_MARKER_MISMATCH");}}c.setAutoCommit(false);return c;}catch(Exception e){c.close();throw e;}
  }
  public synchronized Snapshot confirm()throws Exception{
   try(Connection c=connection(true)){Snapshot snap=RealJdbcStore.read(c);verifySnapshot(snap);
    try(Statement st=c.createStatement()){st.setQueryTimeout(2);try(ResultSet rs=st.executeQuery("SELECT COUNT(*) FROM manual_import_receipt")){require(rs.next()&&rs.getLong(1)==snap.runs().size(),"INTEGRATED_RECEIPT_COUNT_MISMATCH");}}
    for(var run:snap.runs())try(PreparedStatement st=c.prepareStatement("SELECT source_id,origin_url,obtained_at,input_sha256,input_kind,operation_kind,total_count,excluded_count FROM manual_import_receipt WHERE run_id=?")){
     st.setQueryTimeout(2);st.setLong(1,run.id());try(ResultSet rs=st.executeQuery()){
      require(rs.next(),"INTEGRATED_RECEIPT_MISSING");var r=new IntegratedAuthority.Receipt(rs.getString(1),rs.getString(2),rs.getObject(3,OffsetDateTime.class).toInstant(),rs.getString(4),rs.getString(5));
      require(r.source().equals(run.source())&&r.kind().equals(ctx.receipt().kind())&&!r.obtained().isAfter(run.started())&&rs.getString(6).equals("MANUAL_XML_IMPORT")&&rs.getInt(7)==run.inserted()+run.updated()+run.unchanged()+rs.getInt(8)&&!rs.next(),"INTEGRATED_RECEIPT_MISMATCH");
     }
    }for(var a:snap.articles())if(!ctx.demo&&a.source().equals("SRC-02"))D062Mapping.verifyStored(c,a);c.commit();return snap;
   }
  }
  synchronized RealStorageService.Result importXml()throws Exception{
   require(action==Action.IMPORT&&selection==null,"INTEGRATED_SESSION_ACTION");Instant started=Instant.now();byte[] input=ctx.input(Action.IMPORT);var parsed=D061Selection.parse(ctx,input);Instant finished=Instant.now();var bundle=ctx.bundle();selection=D061Selection.audit(ctx,input,select(ctx,parsed,bundle,finished));
   var rule=RealAuthority.current(bundle,ctx.source,finished);var grants=RealAuthority.storageGrants(bundle,ctx.source,selection.accepted(),started,finished);
   var batch=new Batch(ctx.source,selection.accepted(),rule.policy(),grants,started,finished);
   Snapshot before=confirm();var source=before.sources().stream().filter(s->s.id().equals(ctx.source)).findFirst().orElseThrow();
   require(source.inputAllowed()&&source.storageAllowed()&&rule.policy().equals(source.policy()),"INTEGRATED_REVIEW_REQUIRED");return RealStorageService.coordinate(batch,this);
  }
  public synchronized RealStorageService.Tx begin()throws Exception{
   require(action==Action.IMPORT&&selection!=null,"INTEGRATED_READ_ONLY_SESSION");Connection c=connection(false);var tx=new RealJdbcStore.JdbcTx(c,id->{require(id.equals(ctx.source),"INTEGRATED_SOURCE_MISMATCH");try{ctx.requireAction(Action.IMPORT);}catch(Exception e){throw new IllegalStateException("INTEGRATED_IMPORT_AUTHORITY_STOP",e);}});
   return new RealStorageService.Tx(){
    public Snapshot snapshot()throws Exception{return tx.snapshot();}
    public void apply(Plan plan)throws Exception{
     require(Set.of("SUCCESS","EMPTY").contains(plan.run().outcome()),"INTEGRATED_BATCH_HELD_STOP");
     tx.apply(plan);Snapshot snap=tx.snapshot();long run=snap.runs().getLast().id();var r=ctx.receipt();
     RealJdbcStore.execute(c,"INSERT INTO manual_import_receipt VALUES(?,?,?,?,?,?,?,?,?,?)",run,r.source(),r.origin(),r.obtained(),r.hash(),r.kind(),ctx.scope().scopeHash(),selection.total(),selection.excluded().size(),"MANUAL_XML_IMPORT");
     for(var excluded:selection.excluded().entrySet())RealJdbcStore.execute(c,"INSERT INTO manual_exclusion VALUES(?,?,?)",run,excluded.getKey(),excluded.getValue());
     for(var a:snap.articles())if(a.source().equals(ctx.source)){if(!ctx.demo&&a.source().equals("SRC-02"))D062Mapping.record(c,a);syncMemberships(c,a);}
    }
    public void commit()throws Exception{ctx.requireAction(Action.IMPORT);tx.commit();}public void rollback()throws Exception{tx.rollback();}public void close()throws Exception{tx.close();}
   };
  }
  private void syncMemberships(Connection c,Article article)throws Exception{
   var candidate=RealAuthority.candidate(article);Set<String> genres=ctx.memberships(candidate);String hash=IntegratedAuthority.key(candidate);var scope=ctx.scopes.get(article.source());
   try(PreparedStatement st=c.prepareStatement("DELETE FROM article_genre WHERE article_id=?")){st.setQueryTimeout(2);st.setLong(1,article.id());st.executeUpdate();}
   for(String g:genres)RealJdbcStore.execute(c,"INSERT INTO article_genre VALUES(?,?,?,?,?)",article.id(),g,hash,scope.scopeHash(),"AUTHOR_CLASSIFIED_EXACT_CANDIDATE");
   require(readMemberships(c,article).equals(genres),"INTEGRATED_CLASSIFICATION_WRITE_MISMATCH");
  }
  private Set<String> readMemberships(Connection c,Article a)throws Exception{
   var result=new HashSet<String>();var scope=ctx.scopes.get(a.source());require(scope!=null,"INTEGRATED_CLASSIFICATION_UNREVIEWED");
   try(PreparedStatement st=c.prepareStatement("SELECT genre_id,candidate_sha,scope_sha,classification_basis FROM article_genre WHERE article_id=?")){
    st.setQueryTimeout(2);st.setMaxRows(13);st.setLong(1,a.id());try(ResultSet rs=st.executeQuery()){while(rs.next())require(result.size()<12&&IntegratedAuthority.key(RealAuthority.candidate(a)).equals(rs.getString(2))&&scope.scopeHash().equals(rs.getString(3))&&"AUTHOR_CLASSIFIED_EXACT_CANDIDATE".equals(rs.getString(4))&&result.add(rs.getString(1)),"INTEGRATED_CLASSIFICATION_STALE");}
   }require(result.equals(ctx.memberships(RealAuthority.candidate(a))),"INTEGRATED_CLASSIFICATION_STALE");return Set.copyOf(result);
  }
  private RealAuthority.Bundle effectiveReview(Connection c,Snapshot snap)throws Exception{
   var base=ctx.bundle();Map<RealAuthority.Key,RealAuthority.ItemRule> items=new HashMap<>(base.items());Instant now=Instant.now();
   for(Article a:snap.articles()){
    var candidate=RealAuthority.candidate(a);var rule=base.item(RealAuthority.Use.SERVE,candidate);var scope=ctx.scopes.get(a.source());
    if(scope==null||!scope.actions().contains(Action.VIEW)||!scope.actions().contains(Action.REVIEW))continue;
    if(!RealAuthority.permitted(rule,RealAuthority.current(base,a.source(),now),now))continue;
    try(PreparedStatement st=c.prepareStatement("SELECT candidate_sha,scope_sha,reviewed_at FROM manual_serve_review WHERE article_id=?")){
     st.setQueryTimeout(2);st.setLong(1,a.id());try(ResultSet rs=st.executeQuery()){
      if(!rs.next())continue;Instant at=rs.getObject(3,OffsetDateTime.class).toInstant();
      if(IntegratedAuthority.key(candidate).equals(rs.getString(1))&&scope.scopeHash().equals(rs.getString(2))&&!at.isBefore(a.last())&&!at.isAfter(now))items.put(new RealAuthority.Key(RealAuthority.Use.SERVE,candidate),new RealAuthority.ItemRule(rule.use(),rule.item(),rule.version(),rule.reference(),at,rule.until(),rule.decision()));
     }
    }
   }return new RealAuthority.Bundle(base.sources(),items,base.previews());
  }
  synchronized void review()throws Exception{
   require(action==Action.REVIEW,"INTEGRATED_SESSION_ACTION");var base=ctx.bundle();boolean committing=false;Snapshot expected;
   try(Connection c=connection(false)){
    try{
     Snapshot before=RealJdbcStore.read(c);Instant now=Instant.now();
     // Explicit post-store exact-item verification. This event never grants missing or denied rights.
     for(var a:before.articles()){
      var scope=ctx.scopes.get(a.source());if(scope==null||!scope.actions().contains(Action.REVIEW)||!scope.actions().contains(Action.VIEW))continue;
      var candidate=RealAuthority.candidate(a);var source=RealAuthority.current(base,a.source(),now);var grant=base.item(RealAuthority.Use.SERVE,candidate);
      if(!RealAuthority.permitted(grant,source,now))continue;syncMemberships(c,a);
      try(PreparedStatement st=c.prepareStatement("DELETE FROM manual_serve_review WHERE article_id=?")){st.setQueryTimeout(2);st.setLong(1,a.id());st.executeUpdate();}
      RealJdbcStore.execute(c,"INSERT INTO manual_serve_review VALUES(?,?,?,?)",a.id(),IntegratedAuthority.key(candidate),scope.scopeHash(),now);
     }
     expected=RealAuthority.apply(before,effectiveReview(c,before),Instant.now());
     for(int i=0;i<before.sources().size();i++){Source old=before.sources().get(i),s=expected.sources().get(i);if(old.equals(s))continue;Policy p=s.policy();RealJdbcStore.execute(c,"UPDATE feed_source SET input_allowed=?,storage_allowed=?,serving_allowed=?,selectable=?,policy_version=?,policy_reference=?,policy_checked_at=? WHERE source_id=?",s.inputAllowed(),s.storageAllowed(),s.servingAllowed(),s.selectable(),p.version(),p.reference(),p.checkedAt(),s.id());}
     for(int i=0;i<before.articles().size();i++){var old=before.articles().get(i);var a=expected.articles().get(i);if(!old.equals(a))RealJdbcStore.execute(c,"UPDATE article SET serving_allowed=? WHERE article_id=?",a.servingAllowed(),a.id());}
     require(expected.equals(RealJdbcStore.read(c)),"INTEGRATED_REVIEW_WRITE_MISMATCH");ctx.requireAction(Action.REVIEW);committing=true;c.commit();
    }catch(Exception e){if(committing)throw new IllegalStateException("INTEGRATED_REVIEW_COMMIT_UNKNOWN_STOP",e);try{c.rollback();}catch(Exception unknown){throw new IllegalStateException("INTEGRATED_REVIEW_ROLLBACK_UNKNOWN_STOP",unknown);}throw e;}
   }require(expected.equals(confirm()),"INTEGRATED_REVIEW_COMMITTED_RESULT_UNVERIFIED_STOP");
  }
  synchronized RealReadEndpoint.VerifiedInput readInput()throws Exception{
   require(action==Action.VIEW,"INTEGRATED_SESSION_ACTION");Snapshot snap=confirm();try(Connection c=connection(true)){var authority=effectiveReview(c,snap);Instant now=Instant.now();var result=new RealReadEndpoint.VerifiedInput(snap,RealAuthority.readReviews(snap,authority,now),now);c.commit();return result;}
  }
  synchronized List<IntegratedExplorationModel.Entry> explorationEntries(RealReadModel.Projection projection)throws Exception{
   List<IntegratedExplorationModel.Entry> entries=new ArrayList<>();try(Connection c=connection(true)){
    IntegratedExploration.verifyCatalog(c);
    for(var a:projection.eligible()){
     var memberships=readMemberships(c,a);if(memberships.isEmpty())continue;
     var one=new RealReadModel.Projection(projection.version(),projection.visible(),List.of(a));var dto=RealReadModel.articles(one,new RealReadModel.Query(List.of(a.source()),projection.version(),1,1));
     @SuppressWarnings("unchecked") var article=(Map<String,Object>)((List<?>)dto.get("items")).getFirst();entries.add(new IntegratedExplorationModel.Entry(a.id(),a.published(),article,memberships));
    }c.commit();return List.copyOf(entries);
   }
  }
  public synchronized void close()throws IOException{if(closed)return;closed=true;try{if(lock.isValid())lock.release();}finally{channel.close();}}
 }
}
