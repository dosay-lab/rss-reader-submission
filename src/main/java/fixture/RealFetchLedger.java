package fixture;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Metadata-only attempt ledger, shared by private preview and collection. No RSS or article values.
 * This persistence/lock behavior is a candidate, not an observed school-filesystem guarantee.
 */
final class RealFetchLedger {
 static final int MAX_BYTES=32768, MAX_PER_SOURCE=100, MAX_ROWS=300;
 static final long MIN_INTERVAL_SECONDS=600;
 static final String HEADER="D053-FETCH-LEDGER-V1\n";
 static final class StoppedBeforeFetch extends IOException { StoppedBeforeFetch(String code,Throwable cause){super(code,cause);} }
 private RealFetchLedger(){}
 static Path privateDir()throws IOException{
  Path root=Path.of("").toAbsolutePath().normalize(),dir=root.resolve("real-review");
  require(root.toRealPath().equals(root)&&Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)&&dir.toRealPath().equals(dir),"REVIEW_DIRECTORY_UNVERIFIED");return dir;
 }
 static final class ActionLock implements AutoCloseable {
  private final FileChannel channel;private final FileLock lock;
  private ActionLock(FileChannel channel,FileLock lock){this.channel=channel;this.lock=lock;}
  public void close()throws IOException{try{lock.release();}finally{channel.close();}}
 }
 static ActionLock lockAction(RealCommand.Command command)throws Exception{
  RealCommand.requireEntry(command);
  Path path=privateDir().resolve("real-action.lock");FileChannel ch=FileChannel.open(path,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
  try{FileLock lock=ch.tryLock();require(lock!=null,"REAL_ACTION_IN_USE");return new ActionLock(ch,lock);}catch(Exception e){ch.close();throw e;}
 }
 /** Pure validation and append planning. Never automatically truncate/reset the ledger. */
 static byte[] append(byte[] before,String source,Instant now){
  RealSourceCatalog.require(source);Objects.requireNonNull(now);require(before!=null&&before.length<=MAX_BYTES&&before.length>=HEADER.length(),"FETCH_LEDGER_INVALID");
  for(byte b:before)require((b>=32&&b<=126)||b==9||b==10,"FETCH_LEDGER_INVALID");
  String text=new String(before,StandardCharsets.US_ASCII);require(text.startsWith(HEADER)&&text.endsWith("\n"),"FETCH_LEDGER_INVALID");String entries=text.substring(HEADER.length());
  Map<String,Instant> last=new HashMap<>();Map<String,Integer> count=new HashMap<>();Instant previous=null;int rows=0;
  for(String line:entries.isEmpty()?new String[0]:entries.substring(0,entries.length()-1).split("\n",-1)){
   String[] f=line.split("\t",-1);require(f.length==2,"FETCH_LEDGER_INVALID");RealSourceCatalog.require(f[0]);Instant t=Instant.parse(f[1]);require(t.toString().equals(f[1]),"FETCH_LEDGER_INVALID");
   require(previous==null||!t.isBefore(previous),"FETCH_LEDGER_CLOCK");Instant prev=last.put(f[0],t);require(prev==null||!t.isBefore(prev.plusSeconds(MIN_INTERVAL_SECONDS)),"FETCH_LEDGER_INTERVAL");
   require(count.merge(f[0],1,Integer::sum)<=MAX_PER_SOURCE&&++rows<=MAX_ROWS,"FETCH_LEDGER_LIMIT");previous=t;
  }
  require(previous==null||!now.isBefore(previous),"FETCH_LEDGER_CLOCK");Instant prev=last.get(source);require(prev==null||!now.isBefore(prev.plusSeconds(MIN_INTERVAL_SECONDS)),"FETCH_INTERVAL_STOP");
  require(rows<MAX_ROWS&&count.getOrDefault(source,0)<MAX_PER_SOURCE,"FETCH_LEDGER_LIMIT");byte[] result=(text+source+"\t"+now+"\n").getBytes(StandardCharsets.US_ASCII);require(result.length<=MAX_BYTES,"FETCH_LEDGER_LIMIT");return result;
 }
 private static byte[] read(FileChannel ch)throws IOException{
  long size=ch.size();if(size<0||size>MAX_BYTES)throw new IOException("FETCH_LEDGER_LIMIT");ByteBuffer buf=ByteBuffer.allocate((int)size);ch.position(0);while(buf.hasRemaining())if(ch.read(buf)<=0)throw new IOException("FETCH_LEDGER_READ_STOP");if(ch.size()!=size)throw new IOException("FETCH_LEDGER_CHANGED");return buf.array();
 }
 private static FileChannel openExisting(Path path)throws IOException{if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("FETCH_LEDGER_INVALID");return FileChannel.open(path,StandardOpenOption.READ,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);}
 static byte[] receive(String source,RealAuthority.Bundle authority,boolean preview,RealFeedInput.VerifiedTransport transport)throws Exception{
  RealExecutionGate.require(source,RealExecutionGate.Action.FETCH);if(preview)RealExecutionGate.require(source,RealExecutionGate.Action.PREVIEW);
  FileChannel opened;
  try{
   Path file=privateDir().resolve("fetch-attempts.tsv");
   opened=openExisting(file); // provision the fixed header once in an approved NEW work area; never recreate a missing ledger
  }catch(Exception e){throw new StoppedBeforeFetch("FETCH_LEDGER_UNAVAILABLE",e);}
  boolean entered=false;
  try(FileChannel ch=opened;FileLock lock=ch.tryLock()){
   require(lock!=null,"FETCH_LEDGER_IN_USE");Instant now=Instant.now();var rule=RealAuthority.current(authority,source,now);require(rule.fetch()==RealAuthority.Decision.ALLOW,"SOURCE_FETCH_DENIED");if(preview)RealAuthority.requirePreview(authority,source,now);
   byte[] old=read(ch),next=append(old,source,now);
   ch.position(old.length);ByteBuffer tail=ByteBuffer.wrap(next,old.length,next.length-old.length);while(tail.hasRemaining())if(ch.write(tail)<=0)throw new IOException("FETCH_LEDGER_WRITE_STOP");ch.force(true);
   require(Arrays.equals(next,read(ch)),"FETCH_LEDGER_CONFIRM_STOP");
   var latest=RealAuthority.current(authority,source,Instant.now());require(latest.fetch()==RealAuthority.Decision.ALLOW,"SOURCE_FETCH_DENIED");if(preview)RealAuthority.requirePreview(authority,source,Instant.now());
   entered=true;return transport.receive(RealSourceCatalog.require(source).feed());
  }catch(Exception e){if(!entered)throw new StoppedBeforeFetch("FETCH_LEDGER_OR_PERMISSION_STOP",e);throw e;}
 }
}
