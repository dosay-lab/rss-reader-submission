package fixture;
import java.time.Instant;
import org.w3c.dom.*;
/** Private-only inventory. Reuses SafeXml; never persists raw XML, body, images or an implicit rights grant. */
final class IntegratedPreview {
 private IntegratedPreview(){}
 static String inspect(IntegratedAuthority.Context context)throws Exception{
  Instant now=Instant.now();var authority=context.bundle();RealAuthority.requirePreview(authority,context.source,now);
  byte[] bytes=context.input(IntegratedAuthority.Action.PREVIEW);var preview=D061Selection.parse(context,bytes);
  var receipt=context.receipt();StringBuilder out=new StringBuilder("PRIVATE_REVIEW_ONLY kind=").append(receipt.kind()).append(" source=").append(receipt.source()).append(" inputBytes=").append(bytes.length).append(" sha256=").append(receipt.hash()).append('\n');
  out.append("origin=").append(receipt.origin()).append(" recordedInputTime=").append(receipt.obtained()).append(" (see local provenance.json for timestamp basis; not an observed network timestamp)\n");
  out.append(RealPreview.format(context.source,preview));
  if(!context.demo&&context.source.equals("SRC-01"))out.append("D061 originalCandidates=36 explicitScopeExclusions=14 remainingForItemReview=22; no rights grant\n");
  if(!context.demo&&context.source.equals("SRC-02"))out.append("D062 originalCandidates=24; exact approved HTTPS mappings only; original HTTP URLs remain in private mapping; STORE/SERVE separate\n");
  out.append("exactDuplicateCount=").append(preview.exactDuplicates()).append(" (same identity/title/URL/date; no DB operation)\n");
  out.append("candidateCount=").append(preview.candidates().size()).append(" guidMissing=").append(preview.identityHolds()).append(" publishedAtMissing=").append(preview.candidates().stream().filter(c->c.publishedAt()==null).count()).append('\n');
  for(int i=0;i<preview.candidates().size();i++)out.append("candidate[").append(i+1).append("] SHA-256=").append(IntegratedAuthority.key(preview.candidates().get(i))).append('\n');
  Document doc=SafeXml.builder(true).parse(new java.io.ByteArrayInputStream(bytes));NodeList all=doc.getElementsByTagNameNS("*","*");int rights=0;
  for(int i=0;i<all.getLength();i++){
   var element=(Element)all.item(i);String name=element.getLocalName();
   if(java.util.Set.of("rights","copyright","license").contains(name)){
    String value=element.getTextContent();if(value.length()>500)value=value.substring(0,500)+" [TRUNCATED: REVIEW REQUIRED]";
    out.append("embeddedRights[").append(++rights).append("] localName=").append(RealPreview.json(name)).append(" text=").append(RealPreview.json(value)).append('\n');
   }
  }
  out.append("embeddedRightsFieldCount=").append(rights).append("; absence is NOT permission. Item-specific third-party rights, personal data and separate terms remain subject to exact-item review. No body/images are approved or saved.\n");
  out.append("STORE/SERVE decisions are not created by PREVIEW. Unreviewed candidates stop the whole batch; explicit exclusions require a pinned DENY reason.\n");return out.toString();
 }
}
