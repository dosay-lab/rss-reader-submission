package fixture;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.*;
import realview.*;
import static fixture.RealStoreModel.require;
import static fixture.ManualXmlAuthority.Action;

/** Fixed local CLI. Real data remains closed before I/O; demo uses bundled hash-bound XML only. */
final class ManualXmlMain {
 private ManualXmlMain(){}
 static int run(String[] args){
  try{
   require(args.length==1&&args[0]!=null&&args[0].matches("--manual\\.mode=[a-z-]+"),"MANUAL_CLI_INVALID");
   String mode=args[0].substring("--manual.mode=".length());boolean demo=mode.startsWith("demo-");String verb=demo?mode.substring(5):mode;
   if(demo&&(verb.equals("prepare")||verb.equals("update-input"))){ManualXmlInput.prepareDemo(verb.equals("update-input"));System.out.println("SELF_AUTHORED_XML_STAGED");return 0;}
   Action action=switch(verb){case "init"->Action.INIT;case "preview"->Action.PREVIEW;case "import"->Action.IMPORT;case "review"->Action.REVIEW;case "view"->Action.VIEW;default->throw new IllegalStateException("MANUAL_CLI_INVALID");};
   var context=ManualXmlAuthority.load(demo,action,Instant.now());
   switch(action){
    case INIT->{ManualXmlStore.initialize(context);try(var s=ManualXmlStore.session(context,Action.REVIEW)){s.review();}System.out.println("MANUAL_DB_INITIALIZED kind="+context.receipt().kind());}
    case PREVIEW->{
     if(demo)System.out.print(ManualXmlWorkflow.preview(context));
     else{var console=RealPreview.privateConsole();RealPreview.show(console,ManualXmlWorkflow.preview(context));}
    }
    case IMPORT->{var r=ManualXmlWorkflow.importXml(context);System.out.println("MANUAL_XML_IMPORT outcome="+r.outcome()+" run="+r.runId()+" inserted="+r.inserted()+" updated="+r.updated()+" unchanged="+r.unchanged()+" kind="+context.receipt().kind()+" sha256="+context.receipt().sha256());return r.mayContinue()?0:1;}
    case REVIEW->{try(var s=ManualXmlStore.session(context,Action.REVIEW)){s.review();}System.out.println("MANUAL_REVIEW_APPLIED");}
    case VIEW->startView(context);
   }return 0;
  }catch(Exception e){String code=e.getMessage();System.err.println("MANUAL_STOP "+(code!=null&&code.matches("[A-Z0-9_]{1,80}")?code:"MANUAL_FAILURE"));return 1;}
 }
 private static void startView(ManualXmlAuthority.Context context)throws Exception{
  var session=ManualXmlStore.session(context,Action.VIEW);
  try{
   var reader=session.reader();var result=reader.sources(Map.of());require(result.status()==200,"MANUAL_VIEW_PREFLIGHT_STOP");
   var snap=session.confirm();String metadata="未取込";
   if(!snap.runs().isEmpty()){var r=session.recorded(snap.runs().getLast().id());metadata="取得元="+r.origin()+" / 入力作成・取得日時="+r.obtained()+" / SHA-256="+r.sha256();}
   String banner=context.demo()?"自作XMLの手動取込確認用です。配信元の実記事ではありません。外部原文リンクは無効です。 ":"SRC-01手動取得XML由来。自動RSS取得は停止中です。 ";
   var descriptor=new ManualViewAssets.Descriptor(context.demo(),banner+metadata,session);
   SpringApplication app=new SpringApplication(ManualViewerConfig.class);app.setWebApplicationType(WebApplicationType.SERVLET);app.setAddCommandLineProperties(false);
   app.setDefaultProperties(Map.of("spring.config.location","classpath:/real-view.properties"));
   app.addInitializers(ctx->{RealViewerConfig.requireSettings(ctx.getEnvironment());ctx.getBeanFactory().registerSingleton("manualReader",reader);ctx.getBeanFactory().registerSingleton("manualViewDescriptor",descriptor);});
   app.run();System.out.println("MANUAL_VIEW http://127.0.0.1:18085/ kind="+context.receipt().kind()+" autoFetch=BLOCKED");
  }catch(Exception e){session.close();throw e;}
 }
}
