package fixture;
import java.util.*;
import java.time.Instant;
import org.springframework.boot.*;
import realview.*;
import static fixture.RealStoreModel.require;
import static fixture.IntegratedAuthority.Action;

/** Fixed source IDs and working-directory paths only. No URL/path/policy/gate override options. */
final class IntegratedMain {
 private IntegratedMain(){}
 static int run(String[] args){
  try{
   Map<String,String> options=new HashMap<>();for(String a:args){require(a!=null&&a.matches("--integrated\\.(action|source)=[A-Za-z0-9-]+"),"INTEGRATED_CLI_INVALID");String[] pair=a.substring(13).split("=",2);require(options.putIfAbsent(pair[0],pair[1])==null,"INTEGRATED_CLI_INVALID");}
   String verb=options.get("action");require(verb!=null,"INTEGRATED_CLI_INVALID");boolean demo=verb.startsWith("demo-");if(demo)verb=verb.substring(5);
   if(demo&&verb.equals("prepare")){require(options.size()==1,"INTEGRATED_CLI_INVALID");IntegratedAuthority.prepareDemo();System.out.println("INTEGRATED_SELF_AUTHORED_INPUT_READY");return 0;}
   String source=options.get("source");require(source!=null&&options.size()==2,"INTEGRATED_CLI_INVALID");
   Action action=switch(verb){case "init"->Action.INIT;case "preview"->Action.PREVIEW;case "import"->Action.IMPORT;case "review"->Action.REVIEW;case "view"->Action.VIEW;default->throw new IllegalStateException("INTEGRATED_CLI_INVALID");};
   var context=IntegratedAuthority.load(demo,source,action);
   switch(action){
    case INIT->{IntegratedStore.initialize(context);System.out.println("INTEGRATED_DB_INITIALIZED kind="+context.receipt().kind());}
    case PREVIEW->{
     // Real preview requires a private interactive console BEFORE opening the actual XML.
     java.io.Console console=demo?null:RealPreview.privateConsole();
     String text=IntegratedPreview.inspect(context);
     if(demo)System.out.print(text);else RealPreview.show(console,text);
    }
    case IMPORT->{try(var session=IntegratedStore.session(context,Action.IMPORT)){var r=session.importXml();System.out.println("MANUAL_XML_IMPORT source="+source+" kind="+context.receipt().kind()+" outcome="+r.outcome()+" run="+r.runId()+" inserted="+r.inserted()+" updated="+r.updated()+" unchanged="+r.unchanged());return r.mayContinue()?0:1;}}
    case REVIEW->{try(var session=IntegratedStore.session(context,Action.REVIEW)){session.review();}System.out.println("INTEGRATED_EXACT_REVIEW_APPLIED");}
    case VIEW->view(context);
   }return 0;
  }catch(Exception e){String message=e.getMessage();System.err.println("INTEGRATED_STOP "+(message!=null&&message.matches("[A-Z0-9_]{1,100}")?message:"INTEGRATED_FAILURE"));return 1;}
 }
 private static void view(IntegratedAuthority.Context context)throws Exception{
  var session=IntegratedStore.session(context,Action.VIEW);
  try{
   var api=new IntegratedExploration(session);require(api.sources(Map.of()).status()==200&&api.genres(Map.of()).status()==200,"INTEGRATED_VIEW_PREFLIGHT_STOP");
   SpringApplication app=new SpringApplication(IntegratedViewerConfig.class);app.setWebApplicationType(WebApplicationType.SERVLET);app.setAddCommandLineProperties(false);app.setDefaultProperties(Map.of("spring.config.location","classpath:/real-view.properties"));
   app.addInitializers(ctx->{RealViewerConfig.requireSettings(ctx.getEnvironment());ctx.getBeanFactory().registerSingleton("integratedReadApi",api);ctx.getBeanFactory().registerSingleton("integratedDescriptor",new IntegratedViewerConfig.Descriptor(context.demo,session));});
   var running=app.run();
   try{
    long pid=ProcessHandle.current().pid();var proof=java.nio.file.Path.of("private-review");java.nio.file.Files.createDirectories(proof);
    java.nio.file.Files.writeString(proof.resolve("server-pid-"+System.currentTimeMillis()+".txt"),Long.toString(pid),java.nio.file.StandardOpenOption.CREATE_NEW);
    if(!context.demo)D061LoopbackEvidence.capture(api);
    System.out.println("INTEGRATED_VIEW http://127.0.0.1:18085/ kind="+context.receipt().kind()+" automaticFetch=BLOCKED PID="+pid);
    // Current process only, interactive console only. No HTTP control, signals or forced termination.
    var console=System.console();require(console!=null,"D061_PRIVATE_CONSOLE_REQUIRED");
    String line;do{line=console.readLine("Browser checks complete: enter STOP for graceful shutdown: ");require(line!=null,"D061_STOP_INPUT_UNCONFIRMED");}while(!line.equals("STOP"));
   }finally{running.close();}
   require(!running.isActive(),"D061_CONTEXT_STOP_UNCONFIRMED");System.out.println("D061_GRACEFUL_CONTEXT_CLOSED; JVM exit verified by caller");
  }catch(Exception e){session.close();throw e;}
 }
}
