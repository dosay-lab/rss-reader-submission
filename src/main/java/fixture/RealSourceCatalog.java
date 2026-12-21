package fixture;

import java.net.URI;
import java.util.*;

/** D-052 candidate catalog. A URL in this catalog is not permission to fetch. */
final class RealSourceCatalog {
 enum LinkMode { SAME_TAB, NEW_TAB }
 record Source(String id, String name, URI feed, String attribution, LinkMode linkMode,
               Set<String> candidateOriginalHosts, List<URI> policyDocuments) {
  Source { candidateOriginalHosts=Set.copyOf(candidateOriginalHosts); policyDocuments=List.copyOf(policyDocuments); }
 }
 private static final List<Source> SOURCES=List.of(
  new Source("SRC-01","\u30c7\u30b8\u30bf\u30eb\u5e81",URI.create("https://www.digital.go.jp/rss/news.xml"),"\u51fa\u5178\uff1a\u30c7\u30b8\u30bf\u30eb\u5e81",LinkMode.SAME_TAB,
   Set.of("www.digital.go.jp"),List.of(URI.create("https://www.digital.go.jp/rss"),URI.create("https://www.digital.go.jp/copyright-policy"))),
  new Source("SRC-02","\u56fd\u571f\u4ea4\u901a\u7701",URI.create("https://www.mlit.go.jp/pressrelease.rdf"),"\u51fa\u5178\uff1a\u56fd\u571f\u4ea4\u901a\u7701\u30a6\u30a7\u30d6\u30b5\u30a4\u30c8",LinkMode.NEW_TAB,
   Set.of("www.mlit.go.jp"),List.of(URI.create("https://www.mlit.go.jp/page/rssinfo.html"),URI.create("https://www.mlit.go.jp/link.html"))),
  new Source("SRC-03","\u56fd\u7acb\u56fd\u4f1a\u56f3\u66f8\u9928 \u30ea\u30b5\u30fc\u30c1\u30fb\u30ca\u30d3",URI.create("https://ndlsearch.ndl.go.jp/rss/ndls/rnavi-article.xml"),"\u51fa\u5178\uff1a\u56fd\u7acb\u56fd\u4f1a\u56f3\u66f8\u9928 \u30ea\u30b5\u30fc\u30c1\u30fb\u30ca\u30d3",LinkMode.SAME_TAB,
   Set.of("ndlsearch.ndl.go.jp"),List.of(URI.create("https://www.ndl.go.jp/service/rssemag"),URI.create("https://ndlsearch.ndl.go.jp/rnavi/about/sitepolicy"),URI.create("https://www.ndl.go.jp/sitepolicy/terms")))
 );
 private RealSourceCatalog(){}
 static List<Source> all(){return SOURCES;}
 static Source require(String id){return SOURCES.stream().filter(s->s.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("SOURCE_NOT_REGISTERED"));}
 /** Conservative *candidate* URL syntax/host check; rights and the final browser link are separate. */
 static URI candidateOriginal(Source source,String text){
  if(text==null||text.length()>500||text.isBlank()||text.chars().anyMatch(c->c<=32||c>=127||c=='\\'))throw new IllegalArgumentException("ORIGINAL_UNREVIEWED");
  URI u;
  try{u=URI.create(text);}catch(IllegalArgumentException e){throw new IllegalArgumentException("ORIGINAL_UNREVIEWED");}
  String host=u.getHost();
  if(!"https".equals(u.getScheme())||host==null||!source.candidateOriginalHosts().contains(host)||
     u.getRawUserInfo()!=null||u.getPort()!=-1||!host.equals(u.getRawAuthority())||u.getRawFragment()!=null||
     u.getRawPath()==null||!u.getRawPath().startsWith("/")||u.getRawPath().startsWith("//")||!u.normalize().equals(u))throw new IllegalArgumentException("ORIGINAL_UNREVIEWED");
  // Reject encoded control bytes and encoded path separators. No URL normalization/redirect here.
  String lower=text.toLowerCase(Locale.ROOT);
  if(lower.matches(".*%(0[0-9a-f]|1[0-9a-f]|7f|5c|2f|2e).*"))throw new IllegalArgumentException("ORIGINAL_UNREVIEWED");
  if(source.id().equals("SRC-03")&&!u.getRawPath().startsWith("/rnavi/"))throw new IllegalArgumentException("ORIGINAL_UNREVIEWED");
  return u;
 }
 static final String CLASSIFICATION_NOTICE="\u30b8\u30e3\u30f3\u30eb\u5206\u985e\u30fb\u95a2\u9023\u30b8\u30e3\u30f3\u30eb\u306f\u5236\u4f5c\u8005\u72ec\u81ea\u306e\u5224\u65ad\u306b\u57fa\u3065\u304f\u3082\u306e\u3067\u3042\u308a\u3001\u60c5\u5831\u63d0\u4f9b\u5143\u306b\u3088\u308b\u516c\u5f0f\u5206\u985e\u3067\u306f\u3042\u308a\u307e\u305b\u3093\u3002";
}
