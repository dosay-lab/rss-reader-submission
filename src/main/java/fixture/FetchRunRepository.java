package fixture;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.OffsetDateTime;
import java.util.*;
@Repository
public class FetchRunRepository {
 final JdbcTemplate j;public FetchRunRepository(JdbcTemplate j){this.j=j;}
 public void add(String source,String outcome,int inserted,int updated,int unchanged,String error,OffsetDateTime now){j.update("INSERT INTO fetch_run(source_id,started_at,finished_at,outcome,inserted_count,updated_count,unchanged_count,error_code) VALUES(?,?,?,?,?,?,?,?)",source,now,now,outcome,inserted,updated,unchanged,error);}
 public List<Map<String,Object>> snapshot(){return j.queryForList("SELECT * FROM fetch_run ORDER BY run_id");}
}
