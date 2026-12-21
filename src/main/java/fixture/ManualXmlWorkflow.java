package fixture;
import java.time.Instant;
import static fixture.RealStoreModel.*;
import static fixture.ManualXmlAuthority.Action;

/** Local input -> existing safe parser/exact grants/store coordinator; never VerifiedTransport. */
final class ManualXmlWorkflow {
 private ManualXmlWorkflow(){}
 static String preview(ManualXmlAuthority.Context ctx)throws Exception{
  byte[] bytes=ManualXmlInput.read(ctx,Action.PREVIEW);Instant now=Instant.now();
  RealAuthority.requirePreview(ctx.review(Action.PREVIEW,now),ManualXmlInput.SOURCE,now);
  return "INPUT_KIND="+ctx.receipt().kind()+" origin="+ctx.receipt().origin()+" obtained="+ctx.receipt().obtained()+" sha256="+ctx.receipt().sha256()+"\n"+RealPreview.format(ManualXmlInput.SOURCE,RealFeedParser.parse(ManualXmlInput.SOURCE,bytes));
 }
 static RealStorageService.Result importXml(ManualXmlAuthority.Context ctx)throws Exception{
  Instant started=Instant.now();byte[] bytes=ManualXmlInput.read(ctx,Action.IMPORT);
  var parsed=RealFeedParser.parse(ManualXmlInput.SOURCE,bytes);Instant finished=Instant.now();
  var review=ctx.review(Action.IMPORT,finished);var source=RealAuthority.current(review,ManualXmlInput.SOURCE,finished);
  var grants=RealAuthority.storageGrants(review,ManualXmlInput.SOURCE,parsed,started,finished);
  var batch=new Batch(ManualXmlInput.SOURCE,parsed,source.policy(),grants,started,finished);
  try(var session=ManualXmlStore.session(ctx,Action.IMPORT)){
   var before=session.confirm();require(before.equals(RealAuthority.apply(before,review,finished)),"MANUAL_REVIEW_APPLICATION_REQUIRED");
   var result=RealStorageService.coordinate(batch,session);
   require(session.recorded(result.runId()).equals(ctx.receipt()),"MANUAL_COMMITTED_RECEIPT_UNVERIFIED_STOP");
   return result;
  }
 }
}
