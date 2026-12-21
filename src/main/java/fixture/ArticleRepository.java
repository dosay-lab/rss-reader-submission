package fixture;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
@Repository
public class ArticleRepository {
 final JdbcTemplate j;public ArticleRepository(JdbcTemplate j){this.j=j;}
 public List<Map<String,Object>> candidates(String source,ParsedArticle a){return j.queryForList("SELECT * FROM article WHERE source_id=? AND (external_id=? OR comparison_url=?) ORDER BY article_id",source,a.guid(),a.comparisonUrl());}
 public List<Map<String,Object>> snapshot(){return j.queryForList("SELECT * FROM article ORDER BY article_id");}
}
