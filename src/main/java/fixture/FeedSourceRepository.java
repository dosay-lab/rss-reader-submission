package fixture;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
@Repository
public class FeedSourceRepository {
 final JdbcTemplate j;public FeedSourceRepository(JdbcTemplate j){this.j=j;}
 public List<Map<String,Object>> all(){return j.queryForList("SELECT * FROM feed_source ORDER BY source_id");}
 public boolean canStore(String id){return Boolean.TRUE.equals(j.queryForObject("SELECT input_allowed AND storage_allowed FROM feed_source WHERE source_id=?",Boolean.class,id));}
 public void outcome(String id,String result,java.time.OffsetDateTime now,boolean complete){j.update("UPDATE feed_source SET collection_state='IDLE',last_outcome=?,last_attempt_at=?,last_success_at=CASE WHEN ? THEN ? ELSE last_success_at END,last_complete_at=CASE WHEN ? THEN ? ELSE last_complete_at END WHERE source_id=?",result,now,complete,now,complete,now,id);}
}
