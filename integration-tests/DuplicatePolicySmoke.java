package fixture;
import java.net.URI;
import java.time.Instant;
import java.util.*;
final class DuplicatePolicySmoke {
 static void check(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] a)throws Exception {
  var x=new RealFeedParser.Candidate("SRC-01","a","title",URI.create("https://www.digital.go.jp/news/a"),Instant.EPOCH);
  var y=new RealFeedParser.Candidate("SRC-01","b","other",URI.create("https://www.digital.go.jp/news/b"),Instant.EPOCH);
  var m=RealFeedParser.class.getDeclaredMethod("checked",RealFeedParser.Format.class,List.class);m.setAccessible(true);
  var p=(RealFeedParser.Preview)m.invoke(null,RealFeedParser.Format.RSS_2_0,List.of(x,x,y));
  check(p.candidates().size()==2&&p.exactDuplicates()==1);
  check(p.selecting(List.of(y)).exactDuplicates()==1);
  check(p.selecting(List.of(y)).candidates().equals(List.of(y)));
  check(RealFeedParser.Preview.forIdentity(x).exactDuplicates()==0);
  check(IntegratedAuthority.key(x).equals(ManualXmlInput.hash(RealPreview.format(x.sourceId(),RealFeedParser.Preview.forIdentity(x)).getBytes(java.nio.charset.StandardCharsets.UTF_8))));
  for(var z:List.of(new RealFeedParser.Candidate("SRC-01","a","different",x.original(),Instant.EPOCH),new RealFeedParser.Candidate("SRC-01","c","different",x.original(),Instant.EPOCH))){
   try{m.invoke(null,RealFeedParser.Format.RSS_2_0,List.of(x,z));throw new AssertionError();}catch(java.lang.reflect.InvocationTargetException e){check(e.getCause() instanceof IllegalArgumentException);}
  }
  System.out.println("DUPLICATE_POLICY_SMOKE 3/3 PASS");
 }
}
