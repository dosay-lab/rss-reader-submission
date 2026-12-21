package fixture;
import java.nio.charset.*;
import java.nio.*;
import java.util.*;
import static fixture.RealStoreModel.require;
/** D-061 exact original + ALL ordered candidates + approved exclusions; no fuzzy identity rule. */
final class D061Selection {
 private static final Set<Integer> EXCLUDED=Set.of(2,3,4,5,6,7,8,17,20,24,30,31,32,34);
 record Decision(List<RealFeedParser.Candidate> kept,Map<String,String> excluded,int total){Decision{kept=List.copyOf(kept);excluded=Map.copyOf(excluded);}}
 private D061Selection(){}
 static String decoded(String s)throws Exception{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Base64.getDecoder().decode(s))).toString();}
 static Decision match(List<RealFeedParser.Candidate> rows,byte[] plan)throws Exception{
  String[] lines=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(plan)).toString().split("\n",-1);
  require(lines.length==39&&lines[0].equals("D061-EXACT-SELECTION-V1")&&lines[1].equals("36\t14")&&lines[38].isEmpty()&&rows.size()==36,"D061_PLAN_SHAPE");
  List<RealFeedParser.Candidate> kept=new ArrayList<>();Map<String,String> excluded=new LinkedHashMap<>();
  for(int i=0;i<rows.size();i++){
   var c=rows.get(i);String[] f=lines[i+2].split("\t",-1);int ordinal=i+1;
   require(f.length==7&&f[0].equals(Integer.toString(ordinal))&&"SRC-01".equals(c.sourceId())&&Objects.equals(c.externalId(),f[1].equals("-")?null:decoded(f[1]))&&c.title().equals(decoded(f[2]))&&c.original().toASCIIString().equals(decoded(f[3]))&&Objects.equals(c.publishedAt()==null?null:c.publishedAt().toString(),f[4].equals("-")?null:f[4]),"D061_ALL_CANDIDATES_MISMATCH");
   if(EXCLUDED.contains(ordinal)){
    String reason=ordinal==20||ordinal==34?"D061_VIDEO_NOTICE_OUT_OF_SCOPE":"D061_SHARED_PROCUREMENT_INDEX_OUT_OF_SCOPE";
    require(f[5].equals("EXCLUDE")&&f[6].equals(reason),"D061_EXCLUSION_MISMATCH");require(excluded.put(IntegratedAuthority.key(c),reason)==null,"D061_EXCLUSION_MISMATCH");
   }else{require(f[5].equals("KEEP_FOR_REVIEW")&&f[6].equals("ITEM_RIGHTS_REVIEW_REQUIRED"),"D061_EXCLUSION_MISMATCH");kept.add(c);}
  }require(kept.size()==22&&excluded.size()==14,"D061_EXCLUSION_MISMATCH");return new Decision(kept,excluded,36);
 }
 private static byte[] plan(byte[] xml)throws Exception{
  require(D061Pins.SRC01_XML!=null&&D061Pins.SRC01_PLAN!=null&&ManualXmlInput.hash(xml).equals(D061Pins.SRC01_XML),"D061_ORIGINAL_HASH_MISMATCH");
  byte[] plan=ManualXmlInput.bounded(ManualXmlInput.directory("integrated-review").resolve("SRC-01.selection.tsv"),65536);
  require(ManualXmlInput.hash(plan).equals(D061Pins.SRC01_PLAN),"D061_PLAN_HASH_MISMATCH");return plan;
 }
 static RealFeedParser.Preview parse(IntegratedAuthority.Context ctx,byte[] xml)throws Exception{
  if(!ctx.demo&&ctx.source.equals("SRC-02"))return D062Mapping.parse(ctx,xml);
  if(ctx.demo||!ctx.source.equals("SRC-01"))return RealFeedParser.parse(ctx.source,xml);
  byte[] plan=plan(xml);return RealFeedParser.parseReviewed(ctx.source,xml,rows->{try{return match(rows,plan).kept();}catch(RuntimeException e){throw e;}catch(Exception e){throw new IllegalStateException("D061_PLAN_REJECTED",e);}});
 }
 static IntegratedStore.Selection audit(IntegratedAuthority.Context ctx,byte[] xml,IntegratedStore.Selection selected)throws Exception{
  if(!ctx.demo&&ctx.source.equals("SRC-02"))return D062Mapping.audit(ctx,xml,selected);
  if(ctx.demo||!ctx.source.equals("SRC-01"))return selected;
  byte[] plan=plan(xml);List<Decision> decision=new ArrayList<>();
  RealFeedParser.parseReviewed(ctx.source,xml,rows->{try{var d=match(rows,plan);decision.add(d);return d.kept();}catch(Exception e){throw new IllegalStateException("D061_PLAN_REJECTED",e);}});
  var d=decision.getFirst();Map<String,String> all=new LinkedHashMap<>(d.excluded());for(var e:selected.excluded().entrySet())require(all.putIfAbsent(e.getKey(),e.getValue())==null,"D061_EXCLUSION_MISMATCH");
  return new IntegratedStore.Selection(selected.accepted(),all,d.total());
 }
}
