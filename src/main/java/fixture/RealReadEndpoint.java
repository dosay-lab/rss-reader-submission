package fixture;

import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.*;

/** Framework-neutral IF-01/02 endpoint boundary. No live authority loader or runtime registration. */
public final class RealReadEndpoint {
 public record Response(int status,Map<String,Object> body){}
 public interface Reader { Response sources(Map<String,List<String>> raw); Response articles(Map<String,List<String>> raw); }
 record VerifiedInput(Snapshot snapshot,RealReadModel.ReviewSet review,Instant now){}
 @FunctionalInterface interface Input { VerifiedInput read()throws Exception; }
 private RealReadEndpoint(){}
 private static Response failure(int status,String code){return new Response(status,Map.of("code",code,"message","Request cannot be served"));}
 private static Response respond(boolean catalog,Map<String,List<String>> raw,Input input){
  try{
   RealReadModel.Query q=null;if(catalog)RealReadModel.noQuery(raw);else q=RealReadModel.query(raw);
   VerifiedInput checked=input.read();var projected=RealReadModel.project(checked.snapshot(),checked.review(),checked.now());
   return new Response(200,catalog?RealReadModel.sources(projected):RealReadModel.articles(projected,q));
  }catch(RealReadModel.Error e){return failure(e.status,e.code);}catch(Exception e){return failure(503,"SERVICE_UNAVAILABLE");}
 }
 // Production path cannot obtain review inputs from query parameters or caller-supplied flags.
 private static VerifiedInput liveInput()throws Exception{
  var permitted=RealSourceCatalog.all().stream().filter(s->RealExecutionGate.status(s.id(),RealExecutionGate.Action.SERVE).decision()==RealExecutionGate.Decision.ALLOWED).findFirst().orElseThrow(()->new IllegalStateException("BLOCKED_SERVE"));
  RealExecutionGate.require(permitted.id(),RealExecutionGate.Action.SERVE);
  // A trustworthy current review loader and mode/lock integration must be added before reading a live DB.
  throw new IllegalStateException("REAL_SERVING_AUTHORITY_NOT_IMPLEMENTED");
 }
 public static Response liveSources(Map<String,List<String>> raw){return respond(true,raw,RealReadEndpoint::liveInput);}
 public static Response liveArticles(Map<String,List<String>> raw){return respond(false,raw,RealReadEndpoint::liveInput);}
 // Only the fixed real-view startup path can construct this reader. Gate and trusted review are rechecked per request.
 static Reader sessionReader(RealJdbcStore.Session session){
  Input input=()->{Instant now=Instant.now();RealAuthority.Bundle review=RealAuthority.load(now);
   for(var s:RealSourceCatalog.all())if(RealAuthority.current(review,s.id(),now).serve()==RealAuthority.Decision.ALLOW)RealExecutionGate.require(s.id(),RealExecutionGate.Action.SERVE);
   Snapshot snap=session.confirm();Instant checked=Instant.now();return new VerifiedInput(snap,RealAuthority.readReviews(snap,review,checked),checked);};
  return new Reader(){public Response sources(Map<String,List<String>> raw){return respond(true,raw,input);}public Response articles(Map<String,List<String>> raw){return respond(false,raw,input);}};
 }
 // Package-internal composition used by the separately approved D-057 manual session; no public enable flag.
 static Reader reviewedReader(Input input){
  return new Reader(){public Response sources(Map<String,List<String>> raw){return respond(true,raw,input);}public Response articles(Map<String,List<String>> raw){return respond(false,raw,input);}};
 }
 static Response testSources(Map<String,List<String>> raw,Input input){return respond(true,raw,input);}
 static Response testArticles(Map<String,List<String>> raw,Input input){return respond(false,raw,input);}
}
