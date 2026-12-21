package fixture;

import java.time.Instant;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import realview.RealViewerConfig;

/** Dispatch from the existing Boot main. Every real action stops at the gate before I/O today. */
final class RealMain {
 private RealMain(){}
 private static RealFetchLedger.ActionLock viewerActionLock;
 static int run(String[] args){
  try{
   var command=RealCommand.parse(args);RealCommand.requireEntry(command);
   // Do not start a fake/partial collection or create a failure run when no real transport exists.
   RealFeedInput.VerifiedTransport transport=(command.mode()==RealCommand.Mode.COLLECT||command.mode()==RealCommand.Mode.PREVIEW)?verifiedTransport():null;
   Instant now=Instant.now();var authority=RealAuthority.load(now);var rule=RealAuthority.current(authority,command.source(),now);
   var actionLock=RealFetchLedger.lockAction(command);boolean retained=false;
   try{switch(command.mode()){
    case INIT -> {requireRule(rule.store());RealJdbcStore.initialize(command.source());System.out.println("REAL_INIT_FINISHED");}
    case REVIEW -> {requireReviewGates(authority,now);try(var session=RealJdbcStore.session(command.source(),RealExecutionGate.Action.STORE)){session.applyReview(authority,now);}System.out.println("REAL_REVIEW_FINISHED");}
    case PREVIEW -> {RealPreview.requireEntry(command.source(),authority,now);var console=RealPreview.privateConsole();
      byte[] bytes=RealFetchLedger.receive(command.source(),authority,true,transport);
      var current=RealAuthority.load(Instant.now());String text=RealPreview.inspect(command.source(),current,bytes,Instant.now());
      RealPreview.requireEntry(command.source(),current,Instant.now());RealPreview.show(console,text);}
    case COLLECT -> {requireRule(rule.fetch());requireRule(rule.store());try(var session=RealJdbcStore.session(command.source(),RealExecutionGate.Action.STORE)){
      var result=RealPipeline.collect(command.source(),authority,()->RealFetchLedger.receive(command.source(),authority,false,transport),session,Instant::now);
      System.out.println("REAL_COLLECT "+result.outcome()+" run="+result.runId()+" inserted="+result.inserted()+" updated="+result.updated()+" unchanged="+result.unchanged());return RealPipeline.exit(result);
     }}
    case VIEW -> {requireRule(rule.serve());for(var s:RealSourceCatalog.all())if(RealAuthority.current(authority,s.id(),now).serve()==RealAuthority.Decision.ALLOW)RealExecutionGate.require(s.id(),RealExecutionGate.Action.SERVE);startView(command.source());viewerActionLock=actionLock;retained=true;}
   }
   return 0;}finally{if(!retained)actionLock.close();}
  }catch(Exception e){System.err.println("REAL_ACTION_BLOCKED_OR_STOPPED");return 1;}
 }
 private static void requireRule(RealAuthority.Decision decision){RealStoreModel.require(decision==RealAuthority.Decision.ALLOW,"SOURCE_ACTION_NOT_APPROVED");}
 private static void requireReviewGates(RealAuthority.Bundle b,Instant now){
  for(var s:RealSourceCatalog.all()){var r=RealAuthority.current(b,s.id(),now);
   if(r.fetch()==RealAuthority.Decision.ALLOW)RealExecutionGate.require(s.id(),RealExecutionGate.Action.FETCH);
   if(r.store()==RealAuthority.Decision.ALLOW)RealExecutionGate.require(s.id(),RealExecutionGate.Action.STORE);
   if(r.serve()==RealAuthority.Decision.ALLOW)RealExecutionGate.require(s.id(),RealExecutionGate.Action.SERVE);
  }
 }
 private static RealFeedInput.VerifiedTransport verifiedTransport(){return RealApacheTransport.liveTransport();}
 private static void startView(String source)throws Exception{
  var session=RealJdbcStore.session(source,RealExecutionGate.Action.SERVE);
  try{
   // Check a real snapshot/current authority before accepting HTTP. No implicit DB creation.
   var reader=RealReadEndpoint.sessionReader(session);
   RealStoreModel.require(reader.sources(Map.of()).status()==200,"VIEW_PREFLIGHT_STOP");
   SpringApplication app=new SpringApplication(RealViewerConfig.class);app.setWebApplicationType(WebApplicationType.SERVLET);app.setAddCommandLineProperties(false);
   app.setDefaultProperties(Map.of("spring.config.location","classpath:/real-view.properties"));
   app.addInitializers(ctx->{RealViewerConfig.requireSettings(ctx.getEnvironment());ctx.getBeanFactory().registerSingleton("realReadSessionReader",reader);});
   app.run(); // As with the fixture viewer, the process owns the lock until JVM termination.
  }catch(Exception e){session.close();throw e;}
 }
}
