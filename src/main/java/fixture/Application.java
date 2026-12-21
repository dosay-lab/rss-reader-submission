package fixture;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class Application {
 static String mode,action;
 static FileChannel channel; static FileLock lock;
 static final Path ROOT=Path.of("").toAbsolutePath().normalize();
 static final Path DB=ROOT.resolve("data/level02db");
 public static void main(String[] args) throws Exception {
  if(Arrays.stream(args).anyMatch(a->a.startsWith("--submission."))){SubmissionMain.run(args);return;}
  if(Arrays.stream(args).anyMatch(a->a.startsWith("--integrated."))){if(IntegratedMain.run(args)!=0)throw new IllegalStateException("INTEGRATED_ACTION_STOPPED");return;}
  if(Arrays.stream(args).anyMatch(a->a.startsWith("--manual."))){if(ManualXmlMain.run(args)!=0)throw new IllegalStateException("MANUAL_ACTION_STOPPED");return;}
  if(Arrays.stream(args).anyMatch(a->a.startsWith("--real."))){if(RealMain.run(args)!=0)throw new IllegalStateException("REAL_ACTION_STOPPED");return;}
  Map<String,String> options=new HashMap<>();
  for(String a:args){if(!a.matches("--prototype\\.(mode|action)=[A-Za-z0-9-]+"))throw new IllegalArgumentException("Only fixed prototype mode/action options allowed");String[] p=a.substring(12).split("=",2);if(options.put(p[0],p[1])!=null)throw new IllegalArgumentException("Duplicate option");}
  mode=options.get("mode");action=options.get("action");
  if(!Set.of("ingest","view").contains(mode==null?"":mode))throw new IllegalArgumentException("Explicit ingest/view mode required");
  if(mode.equals("view")&&action!=null)throw new IllegalArgumentException("view has no actions");
  if(mode.equals("ingest")&&!Set.of("init","p2-a-initial","p2-a-updated","p2-b-initial","a-empty","a-invalid").contains(action==null?"":action))throw new IllegalArgumentException("Fixed ingest action required");
  if(Files.exists(ROOT.resolve("data/fixturedb.mv.db")))throw new IllegalStateException("LEVEL01_DB_PRESENT_USE_SEPARATE_DIRECTORY");
  if(Files.exists(ROOT.resolve("real-data"),LinkOption.NOFOLLOW_LINKS))throw new IllegalStateException("REAL_DB_PRESENT_USE_SEPARATE_DIRECTORY");
  Files.createDirectories(ROOT.resolve("logs"));
  channel=FileChannel.open(ROOT.resolve("prototype.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
  lock=channel.tryLock();if(lock==null)throw new IllegalStateException("PROTOTYPE_IN_USE");
  try {
   if(!"init".equals(action)&&!Files.isRegularFile(Path.of(DB+".mv.db")))throw new IllegalStateException("DB_MISSING");
   if("init".equals(action)&&Files.exists(Path.of(DB+".mv.db")))throw new IllegalStateException("INIT_REQUIRES_EMPTY_DB");
   SpringApplication app=new SpringApplication(Application.class);app.setWebApplicationType(mode.equals("view")?WebApplicationType.SERVLET:WebApplicationType.NONE);
   var context=app.run();
   var j=context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
   org.slf4j.LoggerFactory.getLogger(Application.class).info("PROCESS pid={} start={} command={} cwd={} db={} url={} WRITE_DELAY={}",ProcessHandle.current().pid(),ProcessHandle.current().info().startInstant().orElse(null),ProcessHandle.current().info().commandLine().orElse("unavailable"),ROOT,j.queryForObject("SELECT DATABASE_PATH()",String.class),j.execute((org.springframework.jdbc.core.ConnectionCallback<String>)c->c.getMetaData().getURL()),j.queryForList("SELECT SETTING_NAME,SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME='WRITE_DELAY'"));
   if(mode.equals("ingest")){try(context){context.getBean(IngestionRunner.class).run(action);} lock.release();channel.close();}
   // View retains the OS lock until the JVM exits. Spring's standard hook closes Hikari.
  }catch(Exception e){if(lock.isValid())lock.release();channel.close();throw e;}
 }
}
