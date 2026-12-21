package fixture;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static fixture.RealStoreModel.*;
import static fixture.ManualXmlAuthority.Action;

/** Separate D-057 DB/lock/marker. Reuses the existing JDBC writes and verified TX coordinator.
 * manual_import_receipt is committed in the SAME transaction as the legacy-named fetch_run row.
 * No automatic FETCH gate or network-attempt ledger is enabled or invoked.
 */
final class ManualXmlStore {
 private static final String MARKER="D057_MANUAL_SRC01_V1";
 private ManualXmlStore(){}
 private static Path dir(ManualXmlAuthority.Context ctx)throws Exception{
  Path root=ManualXmlInput.root();
  require(!Files.exists(root.resolve("data"),LinkOption.NOFOLLOW_LINKS)&&!Files.exists(root.resolve("real-data"),LinkOption.NOFOLLOW_LINKS),"MANUAL_FOREIGN_DB_STOP");
  return root.resolve(ctx.demo()?"manual-demo-data":"manual-data");
 }
 static void initialize(ManualXmlAuthority.Context ctx)throws Exception{
  ctx.requireAction(Action.INIT);Path dir=dir(ctx);Files.createDirectory(dir);
  try(var ch=FileChannel.open(dir.resolve("manual.lock"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var lock=ch.tryLock()){
   require(lock!=null,"MANUAL_DB_IN_USE");
   try(Connection c=RealJdbcStore.open(dir,false,true)){
    String schema;try(InputStream in=ManualXmlStore.class.getResourceAsStream("/real-storage-schema.sql")){require(in!=null,"REAL_SCHEMA_MISSING");schema=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
    schema+="; CREATE TABLE manual_store_meta(schema_id VARCHAR(64) PRIMARY KEY,input_kind VARCHAR(32) NOT NULL);"+
     "CREATE TABLE manual_import_receipt(run_id BIGINT PRIMARY KEY REFERENCES fetch_run(run_id),source_id VARCHAR(64) NOT NULL,origin_url VARCHAR(500) NOT NULL,obtained_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,input_sha256 CHAR(64) NOT NULL,input_kind VARCHAR(32) NOT NULL,operation_kind VARCHAR(32) NOT NULL);";
    for(String sql:schema.replaceAll("(?m)^--.*$","").split(";"))if(!sql.isBlank())try(Statement st=c.createStatement()){st.setQueryTimeout(2);st.execute(sql);}
    c.setAutoCommit(false);boolean committing=false;
    try{
     RealJdbcStore.execute(c,"INSERT INTO real_store_meta(schema_id) VALUES(?)",RealJdbcStore.SCHEMA_ID);
     RealJdbcStore.execute(c,"INSERT INTO manual_store_meta(schema_id,input_kind) VALUES(?,?)",MARKER,ctx.receipt().kind());
     for(var s:RealSourceCatalog.all())RealJdbcStore.execute(c,"INSERT INTO feed_source(source_id,name,input_allowed,storage_allowed,serving_allowed,selectable,collection_state) VALUES(?,?,FALSE,FALSE,FALSE,FALSE,'NOT_FETCHED')",s.id(),s.name());
     marker(c,ctx);verifySnapshot(RealJdbcStore.read(c));committing=true;c.commit();
    }catch(Exception e){if(committing)throw new IllegalStateException("MANUAL_INIT_COMMIT_UNKNOWN_STOP",e);try{c.rollback();}catch(Exception unknown){throw new IllegalStateException("MANUAL_INIT_ROLLBACK_UNKNOWN_STOP",unknown);}throw e;}
   }
  }
 }
 private static void marker(Connection c,ManualXmlAuthority.Context ctx)throws SQLException{
  RealJdbcStore.marker(c);
  try(Statement st=c.createStatement()){st.setQueryTimeout(2);try(ResultSet rs=st.executeQuery("SELECT schema_id,input_kind FROM manual_store_meta")){
   require(rs.next()&&MARKER.equals(rs.getString(1))&&ctx.receipt().kind().equals(rs.getString(2))&&!rs.next(),"MANUAL_DB_MARKER_MISMATCH");
  }}
 }
 static Session session(ManualXmlAuthority.Context ctx,Action action)throws Exception{
  require(Set.of(Action.IMPORT,Action.REVIEW,Action.VIEW).contains(action),"MANUAL_SESSION_MODE");ctx.requireAction(action);Path d=dir(ctx);
  require(Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)&&d.toRealPath().equals(d),"MANUAL_DB_NOT_INITIALIZED");
  Path db=d.resolve("realrssdb.mv.db");require(Files.isRegularFile(db,LinkOption.NOFOLLOW_LINKS)&&db.toRealPath().equals(db),"MANUAL_DB_NOT_INITIALIZED");
  FileChannel ch=FileChannel.open(d.resolve("manual.lock"),StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
  try{var lock=ch.tryLock();require(lock!=null,"MANUAL_DB_IN_USE");return new Session(d,ch,lock,ctx,action);}catch(Exception e){ch.close();throw e;}
 }
 static final class Session implements AutoCloseable,RealStorageService.Port {
  private final Path dir;private final FileChannel channel;private final FileLock lock;private final ManualXmlAuthority.Context ctx;private final Action action;
  private boolean closed;
  private Session(Path d,FileChannel c,FileLock l,ManualXmlAuthority.Context x,Action a){dir=d;channel=c;lock=l;ctx=x;action=a;}
  private void check()throws Exception{require(!closed&&lock.isValid(),"MANUAL_LOCK_LOST");ctx.requireAction(action);}
  private Connection connection(boolean readOnly)throws Exception{check();Connection c=RealJdbcStore.open(dir,readOnly,false);try{marker(c,ctx);c.setAutoCommit(false);return c;}catch(Exception e){c.close();throw e;}}
  public synchronized RealStorageService.Tx begin()throws Exception{
   require(action==Action.IMPORT,"MANUAL_READ_ONLY_SESSION");Connection c=connection(false);
   var tx=new RealJdbcStore.JdbcTx(c,source->{
    require(ManualXmlInput.SOURCE.equals(source),"MANUAL_SOURCE_REJECTED");try{ctx.requireAction(Action.IMPORT);}catch(Exception e){throw new IllegalStateException("MANUAL_IMPORT_PERMISSION_STOP",e);}
   });
   return new RealStorageService.Tx(){
    public Snapshot snapshot()throws Exception{return tx.snapshot();}
    public void apply(Plan plan)throws Exception{
     tx.apply(plan);long run=tx.snapshot().runs().getLast().id();var r=ctx.receipt();
     RealJdbcStore.execute(c,"INSERT INTO manual_import_receipt(run_id,source_id,origin_url,obtained_at,input_sha256,input_kind,operation_kind) VALUES(?,?,?,?,?,?,?)",run,r.source(),r.origin(),r.obtained(),r.sha256(),r.kind(),"MANUAL_XML_IMPORT");
     require(receipt(c,run).equals(r),"MANUAL_RECEIPT_WRITE_MISMATCH");
    }
    public void commit()throws Exception{ctx.requireAction(Action.IMPORT);tx.commit();}
    public void rollback()throws Exception{tx.rollback();}public void close()throws Exception{tx.close();}
   };
  }
  public synchronized Snapshot confirm()throws Exception{
   try(Connection c=connection(true)){
    Snapshot s=RealJdbcStore.read(c);verifySnapshot(s);
    for(var run:s.runs()){
     require(run.source().equals(ManualXmlInput.SOURCE),"MANUAL_SOURCE_REJECTED");var r=receipt(c,run.id());
     require(r.kind().equals(ctx.receipt().kind())&&!r.obtained().isAfter(run.started()),"MANUAL_INPUT_KIND_MISMATCH");
     if(ctx.demo())require(r.sha256().equals(ManualXmlInput.hash(ManualXmlInput.sample(false)))||r.sha256().equals(ManualXmlInput.hash(ManualXmlInput.sample(true))),"MANUAL_DEMO_HASH_REJECTED");
    }
    c.commit();return s;
   }
  }
  synchronized ManualXmlInput.Receipt recorded(long run)throws Exception{try(Connection c=connection(true)){var r=receipt(c,run);c.commit();return r;}}
  synchronized void review()throws Exception{
   require(action==Action.REVIEW,"MANUAL_SESSION_MODE");var authority=ctx.review(Action.REVIEW,Instant.now());Snapshot expected;boolean committing=false;
   try(Connection c=connection(false)){
    try{
     Snapshot before=RealJdbcStore.read(c);expected=RealAuthority.apply(before,authority,Instant.now());
     for(int i=0;i<before.sources().size();i++){
      Source old=before.sources().get(i),s=expected.sources().get(i);if(old.equals(s))continue;Policy p=s.policy();
      RealJdbcStore.execute(c,"UPDATE feed_source SET input_allowed=?,storage_allowed=?,serving_allowed=?,selectable=?,policy_version=?,policy_reference=?,policy_checked_at=? WHERE source_id=?",s.inputAllowed(),s.storageAllowed(),s.servingAllowed(),s.selectable(),p.version(),p.reference(),p.checkedAt(),s.id());
     }
     for(int i=0;i<before.articles().size();i++){Article old=before.articles().get(i),a=expected.articles().get(i);if(!old.equals(a))RealJdbcStore.execute(c,"UPDATE article SET serving_allowed=? WHERE article_id=? AND source_id=?",a.servingAllowed(),a.id(),a.source());}
     require(expected.equals(RealJdbcStore.read(c)),"MANUAL_REVIEW_WRITE_MISMATCH");
    }catch(Exception e){try{c.rollback();}catch(Exception unknown){throw new IllegalStateException("MANUAL_REVIEW_ROLLBACK_UNKNOWN_STOP",unknown);}throw e;}
    ctx.requireAction(Action.REVIEW);committing=true;c.commit();
   }catch(Exception e){if(committing)throw new IllegalStateException("MANUAL_REVIEW_COMMIT_UNKNOWN_STOP",e);throw e;}
   require(expected.equals(confirm()),"MANUAL_REVIEW_POST_COMMIT_MISMATCH");
  }
  RealReadEndpoint.Reader reader(){
   require(action==Action.VIEW,"MANUAL_SESSION_MODE");
   return RealReadEndpoint.reviewedReader(()->{check();Snapshot snap=confirm();Instant now=Instant.now();var review=ctx.review(Action.VIEW,now);return new RealReadEndpoint.VerifiedInput(snap,RealAuthority.readReviews(snap,review,now),now);});
  }
  public synchronized void close()throws IOException{if(closed)return;closed=true;try{if(lock.isValid())lock.release();}finally{channel.close();}}
 }
 private static ManualXmlInput.Receipt receipt(Connection c,long run)throws SQLException{
  try(PreparedStatement st=c.prepareStatement("SELECT source_id,origin_url,obtained_at,input_sha256,input_kind,operation_kind FROM manual_import_receipt WHERE run_id=?")){
   st.setQueryTimeout(2);st.setLong(1,run);try(ResultSet rs=st.executeQuery()){
    require(rs.next()&&"MANUAL_XML_IMPORT".equals(rs.getString(6)),"MANUAL_RECEIPT_MISSING");
    var r=new ManualXmlInput.Receipt(rs.getString(1),rs.getString(2),rs.getObject(3,OffsetDateTime.class).toInstant(),rs.getString(4),rs.getString(5));
    require(!rs.next(),"MANUAL_RECEIPT_DUPLICATE");return r;
   }
  }
 }
}
