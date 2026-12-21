package fixture;

import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static fixture.RealStoreModel.*;

/** Isolated H2 adapter using the existing runtime driver and ordinary JDBC.
 * No Spring bean or CLI registration. Current execution gate stops before any filesystem/DB operation.
 * A trusted policy loader, execution permission, actual H2 tests and a shared viewer lock contract are pending.
 */
final class RealJdbcStore {
 static final String SCHEMA_ID="D052_REAL_LEVEL01_V1";
 private static final String INSERT_ARTICLE="INSERT INTO article(source_id,external_id,comparison_url,original_url,title,published_at,first_stored_at,last_stored_at,identity_state,serving_allowed,policy_version,policy_reference,policy_checked_at,article_review_ref,article_reviewed_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
 private static final String UPDATE_ARTICLE="UPDATE article SET title=?,published_at=?,last_stored_at=?,serving_allowed=FALSE,policy_version=?,policy_reference=?,policy_checked_at=?,article_review_ref=?,article_reviewed_at=? WHERE article_id=? AND source_id=? AND external_id=? AND comparison_url=? AND original_url=? AND identity_state='CONFIRMED'";
 private RealJdbcStore(){}
 static void initialize(String source)throws Exception{
  RealExecutionGate.require(source,RealExecutionGate.Action.STORE);
  Path dir=directory();Files.createDirectory(dir); // no reuse or overwrite; partial initialization must stop
  try(var channel=FileChannel.open(dir.resolve("real-rss.lock"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var lock=channel.tryLock()){
   require(lock!=null,"REAL_DB_IN_USE");
   try(Connection c=open(dir,false,true)){
    String sql;
    try(InputStream in=RealJdbcStore.class.getResourceAsStream("/real-storage-schema.sql")){
     if(in==null)throw new IllegalStateException("REAL_SCHEMA_MISSING");sql=new String(in.readAllBytes(),StandardCharsets.UTF_8);
    }
    // Static resource only; H2 DDL may commit implicitly. Never retry a partial init in place.
    for(String command:sql.replaceAll("(?m)^--.*$","").split(";"))if(!command.isBlank())try(Statement st=c.createStatement()){st.setQueryTimeout(2);st.execute(command);}
    c.setAutoCommit(false);boolean commitEntered=false;
    try{
     execute(c,"INSERT INTO real_store_meta(schema_id) VALUES(?)",SCHEMA_ID);
     for(var s:RealSourceCatalog.all())execute(c,"INSERT INTO feed_source(source_id,name,input_allowed,storage_allowed,serving_allowed,selectable,collection_state) VALUES(?,?,FALSE,FALSE,FALSE,FALSE,'NOT_FETCHED')",s.id(),s.name());
     marker(c);verifySnapshot(read(c));commitEntered=true;c.commit();
    }catch(Exception e){if(commitEntered)throw new IllegalStateException("INIT_COMMIT_UNKNOWN_STOP",e);try{c.rollback();}catch(Exception uncertain){throw new IllegalStateException("INIT_RESULT_UNKNOWN_STOP",uncertain);}throw e;}
   }
  }
 }
 static RealStorageService.Result store(Batch batch)throws Exception{
  RealExecutionGate.require(batch.source(),RealExecutionGate.Action.STORE); // no caller-controlled bypass
  Path dir=directory();require(Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)&&dir.toRealPath().equals(dir)&&Files.isRegularFile(dir.resolve("realrssdb.mv.db"),LinkOption.NOFOLLOW_LINKS),"REAL_DB_NOT_INITIALIZED");
  try(var channel=FileChannel.open(dir.resolve("real-rss.lock"),StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var lock=channel.tryLock()){
   require(lock!=null,"REAL_DB_IN_USE");
   return RealStorageService.store(batch,new RealStorageService.Port(){
    public RealStorageService.Tx begin()throws Exception{
     RealExecutionGate.require(batch.source(),RealExecutionGate.Action.STORE);
     Connection c=open(dir,false,false);
     try{marker(c);c.setAutoCommit(false);require(!c.getAutoCommit(),"TX_STATE");return new JdbcTx(c);}
     catch(Exception failure){c.close();throw failure;}
    }
    public Snapshot confirm()throws Exception{
     RealExecutionGate.require(batch.source(),RealExecutionGate.Action.STORE);
     try(Connection c=open(dir,true,false)){marker(c);c.setAutoCommit(false);Snapshot result=read(c);c.commit();return result;}
    }
   });
  }
 }
 /** Candidate snapshot read, with the same exclusive lock as the writer. No enabled caller yet. */
 static Snapshot readForServing(String source)throws Exception{
  RealExecutionGate.require(source,RealExecutionGate.Action.SERVE);
  Path dir=directory();require(Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)&&dir.toRealPath().equals(dir)&&Files.isRegularFile(dir.resolve("realrssdb.mv.db"),LinkOption.NOFOLLOW_LINKS),"REAL_DB_NOT_INITIALIZED");
  try(var channel=FileChannel.open(dir.resolve("real-rss.lock"),StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var lock=channel.tryLock()){
   require(lock!=null,"REAL_DB_IN_USE");
   try(Connection c=open(dir,true,false)){marker(c);c.setAutoCommit(false);Snapshot snap=read(c);verifyReadShape(snap);c.commit();return snap;}
  }
 }
 /** Exclusive lock spans an entire collect/review action or viewer lifetime, not only one SQL operation. */
 static Session session(String source,RealExecutionGate.Action action)throws Exception{
  require(action==RealExecutionGate.Action.STORE||action==RealExecutionGate.Action.SERVE,"SESSION_MODE");
  RealExecutionGate.require(source,action);
  Path dir=directory();require(Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)&&dir.toRealPath().equals(dir)&&Files.isRegularFile(dir.resolve("realrssdb.mv.db"),LinkOption.NOFOLLOW_LINKS),"REAL_DB_NOT_INITIALIZED");
  FileChannel channel=FileChannel.open(dir.resolve("real-rss.lock"),StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
  try{FileLock lock=channel.tryLock();require(lock!=null,"REAL_DB_IN_USE");return new Session(dir,channel,lock,source,action);}catch(Exception e){channel.close();throw e;}
 }
 static final class Session implements AutoCloseable,RealStorageService.Port{
  private final Path dir;private final FileChannel channel;private final FileLock lock;private final String source;private final RealExecutionGate.Action action;
  private Session(Path d,FileChannel c,FileLock l,String s,RealExecutionGate.Action a){dir=d;channel=c;lock=l;source=s;action=a;}
  private void check(){RealExecutionGate.require(source,action);require(lock.isValid(),"REAL_DB_LOCK_LOST");}
  public RealStorageService.Tx begin()throws Exception{
   check();require(action==RealExecutionGate.Action.STORE,"READ_ONLY_SESSION");Connection c=open(dir,false,false);
   try{marker(c);c.setAutoCommit(false);require(!c.getAutoCommit(),"TX_STATE");return new JdbcTx(c);}catch(Exception e){c.close();throw e;}
  }
  public synchronized Snapshot confirm()throws Exception{check();try(Connection c=open(dir,true,false)){marker(c);c.setAutoCommit(false);Snapshot s=read(c);verifyReadShape(s);c.commit();return s;}}
  synchronized void applyReview(RealAuthority.Bundle review,Instant now)throws Exception{
   check();require(action==RealExecutionGate.Action.STORE,"READ_ONLY_SESSION");
   boolean commitEntered=false;Snapshot expected;
   try(Connection c=open(dir,false,false)){
    marker(c);c.setAutoCommit(false);
    try{Snapshot before=read(c);expected=RealAuthority.apply(before,review,now);
     for(int i=0;i<before.sources().size();i++){Source old=before.sources().get(i),next=expected.sources().get(i);if(old.equals(next))continue;Policy p=next.policy();
      execute(c,"UPDATE feed_source SET input_allowed=?,storage_allowed=?,serving_allowed=?,selectable=?,policy_version=?,policy_reference=?,policy_checked_at=? WHERE source_id=?",next.inputAllowed(),next.storageAllowed(),next.servingAllowed(),next.selectable(),p.version(),p.reference(),p.checkedAt(),next.id());}
     for(int i=0;i<before.articles().size();i++){Article old=before.articles().get(i),next=expected.articles().get(i);if(old.equals(next))continue;
      execute(c,"UPDATE article SET serving_allowed=? WHERE article_id=? AND source_id=?",next.servingAllowed(),next.id(),next.source());}
     require(expected.equals(read(c)),"REVIEW_WRITE_MISMATCH");
    }catch(Exception e){try{c.rollback();}catch(Exception unknown){throw new IllegalStateException("REVIEW_ROLLBACK_UNKNOWN_STOP");}throw e;}
    commitEntered=true;c.commit();
   }catch(Exception e){if(commitEntered)throw new IllegalStateException("REVIEW_COMMIT_UNKNOWN_STOP");throw e;}
   require(expected.equals(confirm()),"REVIEW_COMMITTED_RESULT_UNVERIFIED_STOP");
  }
  public synchronized void close()throws IOException{try{if(lock.isValid())lock.release();}finally{channel.close();}}
 }
 private static Path directory()throws IOException{
  Path root=Path.of("").toAbsolutePath().normalize();require(root.toRealPath().equals(root),"WORK_ROOT_UNVERIFIED");
  require(!Files.exists(root.resolve("data/level02db.mv.db"),LinkOption.NOFOLLOW_LINKS)&&!Files.exists(root.resolve("data/fixturedb.mv.db"),LinkOption.NOFOLLOW_LINKS),"FIXTURE_DB_PRESENT_STOP");
  Path dir=root.resolve("real-data");String path=dir.toString();require(path.chars().noneMatch(ch->ch==';'||Character.isISOControl(ch)),"DB_PATH_UNVERIFIED");return dir;
 }
 static Connection open(Path dir,boolean readOnly,boolean init)throws SQLException{
  String base=dir.resolve("realrssdb").toString().replace('\\','/');
  Connection c=DriverManager.getConnection("jdbc:h2:file:"+base+(init?"":";IFEXISTS=TRUE")+(readOnly?";ACCESS_MODE_DATA=r":""),"sa","");
  try{
   var paths=query(c,"SELECT DATABASE_PATH() AS DB_PATH",1,r->r.getString("DB_PATH"));
   require(paths.size()==1&&paths.getFirst()!=null&&Path.of(paths.getFirst()).toAbsolutePath().normalize().equals(dir.resolve("realrssdb")),"DB_PATH_MISMATCH");
   if(readOnly)c.setReadOnly(true);return c;
  }catch(SQLException|RuntimeException e){c.close();throw e;}
 }
 static void marker(Connection c)throws SQLException{require(query(c,"SELECT schema_id FROM real_store_meta",1,r->r.getString(1)).equals(List.of(SCHEMA_ID)),"REAL_SCHEMA_MISMATCH");}
 private static Instant instant(ResultSet r,String field)throws SQLException{OffsetDateTime t=r.getObject(field,OffsetDateTime.class);return t==null?null:t.toInstant();}
 private static Policy policy(ResultSet r)throws SQLException{
  String v=r.getString("policy_version"),ref=r.getString("policy_reference");Instant at=instant(r,"policy_checked_at");return v==null&&ref==null&&at==null?null:new Policy(v,ref,at);
 }
 static Snapshot read(Connection c)throws SQLException{
  return new Snapshot(
   query(c,"SELECT * FROM feed_source ORDER BY source_id",3,r->new Source(r.getString("source_id"),r.getString("name"),r.getBoolean("input_allowed"),r.getBoolean("storage_allowed"),r.getBoolean("serving_allowed"),r.getBoolean("selectable"),r.getString("collection_state"),r.getString("last_outcome"),instant(r,"last_attempt_at"),instant(r,"last_success_at"),instant(r,"last_complete_at"),policy(r))),
   query(c,"SELECT * FROM article ORDER BY article_id",TOTAL_LIMIT,r->{String url=r.getString("original_url");require(Objects.equals(url,r.getString("comparison_url")),"STORED_URL_MISMATCH");return new Article(r.getLong("article_id"),r.getString("source_id"),r.getString("external_id"),url,r.getString("title"),instant(r,"published_at"),instant(r,"first_stored_at"),instant(r,"last_stored_at"),r.getString("identity_state"),r.getBoolean("serving_allowed"),policy(r),r.getString("article_review_ref"),instant(r,"article_reviewed_at"));}),
   query(c,"SELECT * FROM fetch_run ORDER BY run_id",RUN_LIMIT*3,r->new Run(r.getLong("run_id"),r.getString("source_id"),instant(r,"started_at"),instant(r,"finished_at"),r.getString("outcome"),r.getInt("inserted_count"),r.getInt("updated_count"),r.getInt("unchanged_count"),r.getString("error_code"))));
 }
 @FunctionalInterface private interface ReadRow<T>{T read(ResultSet r)throws SQLException;}
 private static <T> List<T> query(Connection c,String sql,int limit,ReadRow<T> reader)throws SQLException{
  List<T> rows=new ArrayList<>();try(PreparedStatement st=c.prepareStatement(sql)){st.setQueryTimeout(2);st.setMaxRows(limit+1);try(ResultSet rs=st.executeQuery()){while(rs.next()){require(rows.size()<limit,"SNAPSHOT_LIMIT");rows.add(reader.read(rs));}}}return List.copyOf(rows);
 }
 static void execute(Connection c,String sql,Object... values)throws SQLException{
  try(PreparedStatement st=c.prepareStatement(sql)){
   st.setQueryTimeout(2);for(int i=0;i<values.length;i++){Object v=values[i];if(v instanceof Instant t)st.setObject(i+1,t.atOffset(ZoneOffset.UTC));else st.setObject(i+1,v);}
   require(st.executeUpdate()==1,"WRITE_COUNT_MISMATCH");
  }
 }
 static final class JdbcTx implements RealStorageService.Tx {
  private final Connection c;private final java.util.function.Consumer<String> writeAuthority;
  JdbcTx(Connection c){this(c,source->RealExecutionGate.require(source,RealExecutionGate.Action.STORE));}
  // Package-internal storage mechanism reuse. Only the separate pinned D-057 entry supplies this capability.
  JdbcTx(Connection c,java.util.function.Consumer<String> writeAuthority){this.c=c;this.writeAuthority=Objects.requireNonNull(writeAuthority);}
  public Snapshot snapshot()throws SQLException{return read(c);}
  public void apply(Plan p)throws SQLException{
   require(!c.getAutoCommit(),"TX_STATE");Source s=p.sourceAfter();
   writeAuthority.accept(s.id());
   // No implicit approval update. Compare the current policy version/fields in the write transaction.
   execute(c,"UPDATE feed_source SET collection_state=?,last_outcome=?,last_attempt_at=?,last_success_at=?,last_complete_at=? WHERE source_id=? AND input_allowed=TRUE AND storage_allowed=TRUE AND serving_allowed=? AND selectable=? AND policy_version=? AND policy_reference=? AND policy_checked_at=?",s.state(),s.outcome(),s.attempt(),s.success(),s.complete(),s.id(),s.servingAllowed(),s.selectable(),s.policy().version(),s.policy().reference(),s.policy().checkedAt());
   for(Change change:p.changes()){
    Article a=change.value();Policy v=a.policy();
    if(change.kind()==Kind.INSERT)execute(c,INSERT_ARTICLE,a.source(),a.guid(),a.url(),a.url(),a.title(),a.published(),a.first(),a.last(),a.identityState(),false,v.version(),v.reference(),v.checkedAt(),a.reviewRef(),a.reviewedAt());
    else execute(c,UPDATE_ARTICLE,a.title(),a.published(),a.last(),v.version(),v.reference(),v.checkedAt(),a.reviewRef(),a.reviewedAt(),a.id(),a.source(),a.guid(),a.url(),a.url());
   }
   Run r=p.run();execute(c,"INSERT INTO fetch_run(source_id,started_at,finished_at,outcome,inserted_count,updated_count,unchanged_count,error_code) VALUES(?,?,?,?,?,?,?,?)",r.source(),r.started(),r.finished(),r.outcome(),r.inserted(),r.updated(),r.unchanged(),r.error());
  }
  public void commit()throws SQLException{c.commit();}public void rollback()throws SQLException{c.rollback();}public void close()throws SQLException{c.close();}
 }
}
