package fixture;
import java.time.Instant;
public record ParsedArticle(String guid,String comparisonUrl,String originalUrl,String title,Instant publishedAt){}
