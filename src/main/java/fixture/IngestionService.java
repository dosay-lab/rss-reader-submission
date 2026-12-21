package fixture;
import org.springframework.stereotype.Service;
import java.io.*;
@Service
public class IngestionService {
 final FixtureCatalog catalog;final RssParser parser;final ArticlePersistenceService persistence;
 public IngestionService(FixtureCatalog c,RssParser p,ArticlePersistenceService s){catalog=c;parser=p;persistence=s;}
 public record Result(String outcome,java.util.List<ParsedArticle> rows) {
  public Result { rows=java.util.List.copyOf(rows); }
 }
 public Result ingest(String action)throws Exception{
  String source=(action.equals("b-initial")||action.equals("p2-b-initial"))?"B":"A";
  java.util.List<ParsedArticle> rows;
  try(InputStream in=getClass().getResourceAsStream("/fixtures/"+catalog.file(action))){if(in==null)throw new IllegalStateException("FIXTURE_MISSING");rows=parser.parse(in,source);}
  catch(org.xml.sax.SAXException|IllegalArgumentException e){persistence.failure(source,"INVALID","XML_REJECTED");return new Result("INVALID",java.util.List.of());}
  if(action.equals("rollback"))rows=rows.stream().map(a->new ParsedArticle(a.guid(),a.comparisonUrl(),a.originalUrl(),a.title()+" ROLLBACK-ONLY",a.publishedAt())).toList();
  try{persistence.save(source,rows,action.equals("rollback"));return new Result(rows.isEmpty()?"EMPTY":"SUCCESS",rows);}
  catch(ArticlePersistenceService.InjectedFailure e){persistence.failure(source,"FAILED","INJECTED_ROLLBACK");return new Result("FAILED",rows);}
  catch(ArticleIdentityResolver.IdentityHold e){persistence.failure(source,"HELD","IDENTITY_CONFLICT");return new Result("HELD",rows);}
 }
}
