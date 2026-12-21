package fixture;

import java.nio.file.*;
import java.nio.channels.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Separate self-authored DB. Provider records never enter this store. No HTTP writes. */
final class SubmissionStore implements AutoCloseable {
 private final Path directory;private final FileChannel channel;private final FileLock lock;
 SubmissionStore(Path root,boolean initialize)throws Exception{
  Path canonical=root.toAbsolutePath().normalize();require(canonical.equals(canonical.toRealPath()),"SUBMISSION_ROOT_REJECTED");directory=canonical.resolve("submission-data");
  if(initialize){require(!Files.exists(directory,LinkOption.NOFOLLOW_LINKS),"SUBMISSION_INIT_REQUIRES_NEW_DB");Files.createDirectory(directory);}
  require(Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS)&&directory.toRealPath().equals(directory),"SUBMISSION_DB_MISSING");
  channel=FileChannel.open(directory.resolve("submission.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);FileLock acquired;
  try{acquired=channel.tryLock();require(acquired!=null,"SUBMISSION_DB_BUSY");}catch(Exception e){channel.close();throw e;}lock=acquired;
  try{if(initialize){try(Connection c=connection(false,true);Statement st=c.createStatement()){st.setQueryTimeout(3);st.execute("CREATE TABLE submission_meta(marker VARCHAR(64) PRIMARY KEY)");st.execute("INSERT INTO submission_meta VALUES('SUBMISSION_SELF_V1')");st.execute("CREATE TABLE self_article(article_id BIGINT PRIMARY KEY,source_id VARCHAR(16) NOT NULL,guid VARCHAR(32) NOT NULL UNIQUE,title VARCHAR(200) NOT NULL,body VARCHAR(1600) NOT NULL,genre_id VARCHAR(64) NOT NULL,published_at VARCHAR(40) NOT NULL,original_url VARCHAR(80) NOT NULL UNIQUE)");}}else try(Connection c=connection(true,false)){marker(c);}}
  catch(Exception e){close();throw e;}
 }
 private Connection connection(boolean readOnly,boolean create)throws Exception{
  require(lock.isValid(),"SUBMISSION_LOCK_LOST");Path file=directory.resolve("books.mv.db");if(!create)require(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toRealPath().equals(file),"SUBMISSION_DB_MISSING");
  String path=directory.resolve("books").toString().replace('\\','/');require(!path.contains(";"),"SUBMISSION_DB_PATH_REJECTED");
  return DriverManager.getConnection("jdbc:h2:file:"+path+";DB_CLOSE_ON_EXIT=FALSE"+(create?"":";IFEXISTS=TRUE")+(readOnly?";ACCESS_MODE_DATA=r":""),"sa","");
 }
 private static void marker(Connection c)throws Exception{try(Statement s=c.createStatement()){s.setQueryTimeout(3);try(ResultSet r=s.executeQuery("SELECT marker FROM submission_meta")){require(r.next()&&r.getString(1).equals("SUBMISSION_SELF_V1")&&!r.next(),"SUBMISSION_DB_MARKER_MISMATCH");}}}
 synchronized int importBundled()throws Exception{
  List<SubmissionContent.Item> expected=SubmissionContent.all();boolean committing=false;int added=0;
  try(Connection c=connection(false,false)){marker(c);c.setAutoCommit(false);try{
   List<SubmissionContent.Item> before=read(c);require(before.isEmpty()||before.equals(expected),"SUBMISSION_EXISTING_DATA_MISMATCH");
   if(before.isEmpty())for(var a:expected)try(PreparedStatement s=c.prepareStatement("INSERT INTO self_article VALUES(?,?,?,?,?,?,?,?)")){s.setQueryTimeout(3);s.setLong(1,a.id());s.setString(2,a.source());s.setString(3,a.guid());s.setString(4,a.title());s.setString(5,a.body());s.setString(6,a.genre());s.setString(7,a.published().toString());s.setString(8,a.url());s.executeUpdate();added++;}
   require(read(c).equals(expected),"SUBMISSION_IMPORT_VERIFY_FAILED");committing=true;c.commit();
  }catch(Exception e){if(committing)throw new IllegalStateException("SUBMISSION_COMMIT_UNKNOWN_STOP",e);try{c.rollback();}catch(Exception x){throw new IllegalStateException("SUBMISSION_ROLLBACK_UNKNOWN_STOP",x);}throw e;}}
  require(snapshot().equals(expected),"SUBMISSION_COMMITTED_RESULT_UNVERIFIED");return added;
 }
 private static List<SubmissionContent.Item> read(Connection c)throws Exception{List<SubmissionContent.Item> result=new ArrayList<>();try(Statement s=c.createStatement()){s.setQueryTimeout(3);s.setMaxRows(110);try(ResultSet r=s.executeQuery("SELECT article_id,source_id,guid,title,body,genre_id,published_at,original_url FROM self_article ORDER BY article_id")){while(r.next()){var a=new SubmissionContent.Item(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),Instant.parse(r.getString(7)));require(a.url().equals(r.getString(8)),"SUBMISSION_ORIGINAL_MISMATCH");result.add(a);}}}return List.copyOf(result);}
 synchronized List<SubmissionContent.Item> snapshot()throws Exception{try(Connection c=connection(true,false)){marker(c);var rows=read(c);require(rows.equals(SubmissionContent.all()),"SUBMISSION_CORPUS_MISMATCH");return rows;}}
 public synchronized void close()throws java.io.IOException{try{if(lock.isValid())lock.release();}finally{channel.close();}}
}
