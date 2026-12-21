package fixture;
import com.zaxxer.hikari.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Configuration
public class PrototypeConfig {
 @Bean(destroyMethod="close") HikariDataSource dataSource(){
  HikariConfig c=new HikariConfig();String url="jdbc:h2:file:"+Application.DB.toString().replace('\\','/');
  if(Application.mode.equals("view"))url+=";IFEXISTS=TRUE;ACCESS_MODE_DATA=r";
  c.setJdbcUrl(url);c.setUsername("sa");c.setPassword("");c.setMaximumPoolSize(3);c.setMinimumIdle(1);c.setConnectionTimeout(3000);c.setReadOnly(Application.mode.equals("view"));return new HikariDataSource(c);
 }
 @Bean TransactionTemplate transactionTemplate(HikariDataSource ds){return new TransactionTemplate(new DataSourceTransactionManager(ds));}
 @Bean JdbcTemplate jdbcTemplate(HikariDataSource ds){JdbcTemplate j=new JdbcTemplate(ds);j.setQueryTimeout(2);return j;}
}
