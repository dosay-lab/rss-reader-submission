package fixture;

import java.nio.file.*;
import java.util.*;
import org.springframework.boot.*;
import static fixture.RealStoreModel.require;

/** Additive entry. Existing manual/real gates and DBs are unchanged. */
final class SubmissionMain {
 static IntegratedAuthority.Context realContext()throws Exception{
  for(String id:List.of("SRC-03","SRC-01","SRC-02")){
   if(!IntegratedPins.ACTUAL.containsKey(id))continue;
   try{return IntegratedAuthority.load(false,id,IntegratedAuthority.Action.VIEW);}catch(IllegalStateException|IllegalArgumentException held){/* Only that source is held; I/O/access errors propagate. */}
  }
  throw new IllegalStateException("SUBMISSION_NO_CURRENT_REAL_SCOPE");
 }
 static void run(String[] args)throws Exception{
  require(args.length==1&&Set.of("--submission.action=init","--submission.action=import-self","--submission.action=view","--submission.action=check","--submission.action=sync-live").contains(args[0]),"SUBMISSION_CLI_REJECTED");
  String action=args[0].substring("--submission.action=".length());Path root=Path.of("").toAbsolutePath().normalize();Path proof=null;
  try(var self=new SubmissionStore(root,action.equals("init"))){
   if(action.equals("init")){System.out.println("SUBMISSION_SELF_DB_INITIALIZED");return;}
   if(action.equals("import-self")){int n=self.importBundled();System.out.println("SELF_AUTHORED_IMPORT inserted="+n+" unchanged="+(108-n)+" total="+self.snapshot().size());return;}
   if(action.equals("sync-live")){
    try(var live=new LiveMetadataStore(root,true)){
     for(var l:LiveMetadataSync.refresh(live,LiveFeedReader::fetchOfficial))System.out.println("LIVE_RSS_SYNC source="+l.source()+" status="+l.outcome()+" accepted="+l.accepted()+" held="+l.held()+" duplicates="+l.duplicate()+" reason="+l.error());
     var snap=live.snapshot();System.out.println("LIVE_RSS_COUNTS stored="+snap.rows().size());
    }
    return;
   }
   IntegratedStore.Session real=null;LiveMetadataStore live=null;String realState="NOT_IMPORTED";
   try{
    if(LiveMetadataStore.exists(root)){
     live=new LiveMetadataStore(root,false);realState="LIVE_RSS_METADATA";
    }
    if(live==null&&Files.exists(root.resolve("integrated-data"),LinkOption.NOFOLLOW_LINKS)){
     require(Files.isDirectory(root.resolve("integrated-data"),LinkOption.NOFOLLOW_LINKS),"SUBMISSION_REAL_DB_REJECTED");
     try{real=IntegratedStore.session(realContext(),IntegratedAuthority.Action.VIEW);realState="CURRENT_REVIEW_CHECKED";}
     catch(IllegalStateException held){
      if(!"SUBMISSION_NO_CURRENT_REAL_SCOPE".equals(held.getMessage()))throw held;
      realState="ALL_REAL_SOURCES_HELD";
      System.err.println("SUBMISSION_REAL_HELD: no current approved review. Real articles are unavailable; self-authored articles remain available. Do not extend the review expiry without new evidence.");
     }
    }
    var api=new SubmissionApi(self,real,realState,live);var pre=api.get("sources",Map.of());require(pre.status()==200,"SUBMISSION_PREFLIGHT_FAILED");
    if(action.equals("check")){var genres=api.get("genres",Map.of());require(genres.status()==200,"SUBMISSION_PREFLIGHT_FAILED");System.out.println("SUBMISSION_COUNTS "+pre.body().get("totals")+" realState="+pre.body().get("realState"));return;}
    require(System.console()!=null,"SUBMISSION_INTERACTIVE_CONSOLE_REQUIRED");
    Files.createDirectories(root.resolve("private-review"));proof=root.resolve("private-review/submission-process-"+System.currentTimeMillis()+".tsv");
    Files.writeString(proof,ProcessHandle.current().pid()+"\t"+ProcessHandle.current().info().startInstant().orElse(null)+"\t"+root+"\n",java.nio.charset.StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
    SpringApplication app=new SpringApplication(realview.SubmissionViewerConfig.class);app.setWebApplicationType(WebApplicationType.SERVLET);app.setAddCommandLineProperties(false);app.setDefaultProperties(Map.of("spring.config.location","classpath:/real-view.properties","logging.file.name",proof+".log"));
    app.addInitializers(c->{realview.RealViewerConfig.requireSettings(c.getEnvironment());c.getBeanFactory().registerSingleton("submissionApi",api);});
    try(var running=app.run()){
     SubmissionHttpEvidence.capture(api);
     System.out.println("SUBMISSION_VIEW http://127.0.0.1:18085/ pid="+ProcessHandle.current().pid()+" start="+ProcessHandle.current().info().startInstant().orElse(null)+" cwd="+root+" selfDB="+root.resolve("submission-data/books.mv.db")+" realDB="+(real==null?"NONE":root.resolve("integrated-data/realrssdb.mv.db")));
     while(true){String line=System.console().readLine("正常終了は STOP を入力: ");require(line!=null,"SUBMISSION_STOP_INPUT_MISSING");if(line.equals("STOP"))break;}
    }
    System.out.println("SUBMISSION_GRACEFUL_CONTEXT_CLOSED");
   }finally{if(real!=null)real.close();if(live!=null)live.close();}
  }
  if(proof!=null)Files.writeString(Path.of(proof+".closed"),"GRACEFUL_CONTEXT_CLOSED; REAL_AND_SELF_JDBC_LEASES_CLOSED; JVM_EXIT_CHECK_BY_CALLER\n",java.nio.charset.StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
 }
}
