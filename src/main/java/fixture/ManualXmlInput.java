package fixture;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** D-057 fixed local input. No URL fetch, arbitrary path, archive or character rewriting. */
final class ManualXmlInput {
 static final String SOURCE="SRC-01",ORIGIN="https://www.digital.go.jp/rss/news.xml";
 record Receipt(String source,String origin,Instant obtained,String sha256,String kind){
  Receipt{
   require(SOURCE.equals(source)&&ORIGIN.equals(origin)&&ORIGIN.equals(RealSourceCatalog.require(source).feed().toString()),"MANUAL_SOURCE_REJECTED");
   require(obtained!=null&&sha256!=null&&sha256.matches("[0-9a-f]{64}")&&Set.of("SELF_AUTHORED","MANUAL_BROWSER").contains(kind),"MANUAL_RECEIPT_INVALID");
  }
  String line(){return source+"\t"+origin+"\t"+obtained+"\t"+sha256+"\t"+kind;}
 }
 private ManualXmlInput(){}
 static Path root()throws IOException{
  Path p=Path.of("").toAbsolutePath().normalize();
  require(!p.toString().startsWith("\\\\")&&p.toRealPath().equals(p)&&p.toString().chars().noneMatch(c->c==';'||Character.isISOControl(c)),"MANUAL_ROOT_INVALID");return p;
 }
 static Path directory(String name)throws IOException{
  Path p=root().resolve(name);require(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)&&p.toRealPath().equals(p),"MANUAL_DIRECTORY_INVALID");return p;
 }
 static byte[] bounded(Path p,int max)throws IOException{
  require(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.toRealPath().equals(p),"MANUAL_FILE_REJECTED");
  try(InputStream in=Files.newInputStream(p,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
   byte[] bytes=in.readNBytes(max+1);require(bytes.length<=max,"MANUAL_SIZE_LIMIT");return bytes;
  }
 }
 static String hash(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 static byte[] sample(boolean updated)throws Exception{
  String path="/manual-demo/SRC-01-"+(updated?"updated":"initial")+".xml";
  try(InputStream in=ManualXmlInput.class.getResourceAsStream(path)){require(in!=null,"MANUAL_DEMO_RESOURCE_MISSING");byte[] b=in.readNBytes(SafeXml.LIMIT+1);require(b.length<=SafeXml.LIMIT,"MANUAL_SIZE_LIMIT");return b;}
 }
 static Receipt parseReceipt(String text){
  String[] f=text.split("\t",-1);require(f.length==5,"MANUAL_RECEIPT_INVALID");return new Receipt(f[0],f[1],Instant.parse(f[2]),f[3],f[4]);
 }
 static Receipt demoReceipt()throws Exception{
  String text=new String(bounded(directory("manual-demo-input").resolve("receipt.tsv"),4096),StandardCharsets.UTF_8);
  String[] lines=text.split("\n",-1);require(lines.length==3&&lines[0].equals("D057-MANUAL-INPUT-V1")&&lines[2].isEmpty(),"MANUAL_RECEIPT_INVALID");
  Receipt r=parseReceipt(lines[1]);require(r.kind().equals("SELF_AUTHORED")&&(r.sha256().equals(hash(sample(false)))||r.sha256().equals(hash(sample(true)))),"MANUAL_DEMO_HASH_REJECTED");return r;
 }
 static byte[] read(ManualXmlAuthority.Context context,ManualXmlAuthority.Action action)throws Exception{
  context.requireAction(action);Receipt r=context.receipt();require(!r.obtained().isAfter(Instant.now()),"MANUAL_TIME_INVALID");
  byte[] b=bounded(directory(context.demo()?"manual-demo-input":"manual-input").resolve("SRC-01.xml"),SafeXml.LIMIT);
  require(hash(b).equals(r.sha256()),"MANUAL_HASH_MISMATCH");return b;
 }
 static void prepareDemo(boolean updated)throws Exception{
  Path dir=root().resolve("manual-demo-input");byte[] bytes=sample(updated);
  if(!updated){Files.createDirectory(dir);}
  else{
   directory("manual-demo-input");Receipt previous=demoReceipt();require(previous.sha256().equals(hash(sample(false))),"MANUAL_DEMO_UPDATE_ORDER");
   require(hash(bounded(dir.resolve("SRC-01.xml"),SafeXml.LIMIT)).equals(previous.sha256()),"MANUAL_HASH_MISMATCH");
   Files.move(dir.resolve("SRC-01.xml"),dir.resolve("SRC-01.initial.xml"));Files.move(dir.resolve("receipt.tsv"),dir.resolve("receipt.initial.tsv"));
  }
  Receipt r=new Receipt(SOURCE,ORIGIN,Instant.now(),hash(bytes),"SELF_AUTHORED");
  Files.write(dir.resolve("SRC-01.xml"),bytes,StandardOpenOption.CREATE_NEW);
  Files.writeString(dir.resolve("receipt.tsv"),"D057-MANUAL-INPUT-V1\n"+r.line()+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
 }
}
