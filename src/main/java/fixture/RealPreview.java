package fixture;

import java.io.Console;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Private review of an in-memory preview, not storage or serving authorization. */
final class RealPreview {
 private RealPreview(){}
 static Console privateConsole(){Console console=System.console();require(console!=null,"PRIVATE_REVIEW_CONSOLE_REQUIRED");return console;}
 static void requireEntry(String source,RealAuthority.Bundle authority,Instant now){require("SRC-01".equals(source),"PREVIEW_FIRST_SOURCE_ONLY");RealAuthority.requirePreview(authority,source,now);}
 static String inspect(String source,RealAuthority.Bundle authority,byte[] body,Instant now)throws Exception{
  requireEntry(source,authority,now);var p=RealFeedParser.parse(source,body);return format(source,p);
 }
 static String format(String source,RealFeedParser.Preview preview){
  RealSourceCatalog.require(source);require(preview.candidates().size()<=RealFeedParser.MAX_ITEMS,"PREVIEW_LIMIT");
  var out=new StringBuilder("PRIVATE_REVIEW_ONLY format=").append(preview.format()).append(" count=").append(preview.candidates().size()).append('\n');
  for(var c:preview.candidates()){
   require(source.equals(c.sourceId()),"PREVIEW_SOURCE_MISMATCH");
   out.append("{\"sourceId\":").append(json(c.sourceId())).append(",\"externalId\":").append(json(c.externalId())).append(",\"title\":").append(json(c.title())).append(",\"originalUrl\":").append(json(c.original().toASCIIString())).append(",\"publishedAt\":").append(json(c.publishedAt()==null?null:c.publishedAt().toString())).append("}\n");
  }
  return out.toString();
 }
 /** Avoid terminal control/bidi injection. Non-ASCII is escaped exactly, not normalized. */
 static String json(String value){if(value==null)return "null";StringBuilder out=new StringBuilder("\"");for(char c:value.toCharArray()){if(c=='\\'||c=='\"')out.append('\\').append(c);else if(c<32||c>=127)out.append(String.format(Locale.ROOT,"\\u%04x",(int)c));else out.append(c);}return out.append('\"').toString();}
 static void show(Console console,String text){console.writer().print(text);console.writer().flush();require(!console.writer().checkError(),"PRIVATE_REVIEW_OUTPUT_STOP");}
}
