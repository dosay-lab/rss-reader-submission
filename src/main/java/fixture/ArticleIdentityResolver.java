package fixture;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public class ArticleIdentityResolver {
 public Long resolve(List<Map<String,Object>> candidates,ParsedArticle a){if(candidates.isEmpty())return null;if(candidates.size()!=1)throw new IdentityHold();var row=candidates.getFirst();if(!a.guid().equals(row.get("EXTERNAL_ID"))||!a.comparisonUrl().equals(row.get("COMPARISON_URL")))throw new IdentityHold();return ((Number)row.get("ARTICLE_ID")).longValue();}
 static class IdentityHold extends RuntimeException{}
}
