package fixture;

import java.time.Instant;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Pure bounded candidate model. No Spring, DB, network, storage or user settings. */
public final class IntegratedExplorationModel {
    public static final int MAX_GENRES = 12, MAX_ARTICLES = RealStoreModel.TOTAL_LIMIT + 108, MAX_RELATIONS = 36;
    public record Genre(String id, String name, boolean selectable) {
        Map<String,Object> dto() { return Map.of("genreId", id, "name", name, "selectable", selectable); }
    }
    public record Relation(String from, String to) {}
    public record Entry(long id, Instant published, Map<String,Object> article, Set<String> memberships) {
        public Entry {
            article = Collections.unmodifiableMap(new LinkedHashMap<>(article));
            memberships = Set.copyOf(memberships);
        }
    }
    public static final class Problem extends RuntimeException {
        public final int status; public final String code;
        Problem(int status, String code) { super(code); this.status=status; this.code=code; }
    }
    private static Problem unverified() { return new Problem(503,"EXPLORATION_UNVERIFIED"); }
    private static boolean validId(String id) { return id!=null && id.matches("[A-Za-z0-9_-]{1,64}"); }
    private final Map<String,Genre> genres;
    private final List<Relation> relations;
    private final String version;

    public IntegratedExplorationModel(List<Genre> input, List<Relation> links, String sourceVersion) {
        if (input==null || input.isEmpty() || input.size()>MAX_GENRES || links==null || links.size()>MAX_RELATIONS || sourceVersion==null || sourceVersion.isBlank()) throw unverified();
        Map<String,Genre> sorted=new TreeMap<>();
        for (Genre g:input) {
            if (g==null || !validId(g.id()) || g.name()==null || g.name().isBlank() || g.name().length()>100 || sorted.putIfAbsent(g.id(),g)!=null) throw unverified();
        }
        Set<Relation> unique=new HashSet<>();
        for (Relation r:links) {
            if (r==null || r.from()==null || r.to()==null || r.from().equals(r.to()) || !sorted.containsKey(r.from()) || !sorted.containsKey(r.to()) || !unique.add(r)) throw unverified();
        }
        genres=Collections.unmodifiableMap(sorted);
        relations=unique.stream().sorted(Comparator.comparing(Relation::from).thenComparing(Relation::to)).toList();
        version=computeVersion(sourceVersion);
    }
    private String computeVersion(String sourceVersion) {
        // Length-delimited fields avoid ambiguity even with punctuation in names.
        StringBuilder b=new StringBuilder(); append(b,sourceVersion);
        for (Genre g:genres.values()) { append(b,"G"); append(b,g.id()); append(b,g.name()); append(b,Boolean.toString(g.selectable())); }
        for (Relation r:relations) { append(b,"R"); append(b,r.from()); append(b,r.to()); }
        try { return "explore-manual-v1-"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw unverified(); }
    }
    private static void append(StringBuilder b,String s) { b.append(s.length()).append(':').append(s); }
    public Map<String,Object> catalog() {
        return Map.of("catalogVersion",version,"genres",genres.values().stream().filter(Genre::selectable).map(Genre::dto).toList());
    }
    public Map<String,Object> explore(String id,String requestedVersion,int currentPage,int relatedPage,int pageSize,List<Entry> eligible) {
        if (!validId(id)) throw new Problem(400,"INVALID_GENRE_ID");
        if (currentPage<1 || currentPage>3000 || relatedPage<1 || relatedPage>3000 || pageSize<1 || pageSize>50) throw new Problem(400,"INVALID_PAGE");
        if (requestedVersion!=null && !version.equals(requestedVersion)) throw new Problem(409,"CATALOG_CHANGED");
        Genre current=genres.get(id);
        if (current==null || !current.selectable()) throw new Problem(404,"GENRE_NOT_AVAILABLE");
        if (eligible==null || eligible.size()>MAX_ARTICLES) throw unverified();
        Set<Long> uniqueIds=new HashSet<>();
        for (Entry a:eligible) {
            if (a==null || a.id()<1 || !uniqueIds.add(a.id()) || !Long.toString(a.id()).equals(a.article().get("articleId")) || !genres.keySet().containsAll(a.memberships())) throw unverified();
        }
        List<Entry> ordered=eligible.stream().sorted(Comparator.comparing(Entry::published,Comparator.nullsLast(Comparator.reverseOrder())).thenComparingLong(Entry::id)).toList();
        List<String> targets=relations.stream().filter(r->r.from().equals(id)).map(Relation::to).filter(t->genres.get(t).selectable()).toList();
        List<Map<String,Object>> currentItems=new ArrayList<>(), relatedItems=new ArrayList<>(), relatedGenres=new ArrayList<>();
        Set<String> reachable=new HashSet<>();
        for (Entry a:ordered) {
            if (a.memberships().contains(id)) currentItems.add(a.article());
            List<String> matches=targets.stream().filter(a.memberships()::contains).toList();
            if (!matches.isEmpty()) {
                Map<String,Object> dto=new LinkedHashMap<>(a.article());
                dto.put("relatedGenreIds",matches); relatedItems.add(dto); reachable.addAll(matches);
            }
        }
        for (String target:targets) relatedGenres.add(Map.of("genreId",target,"name",genres.get(target).name(),"hasEligibleArticles",reachable.contains(target)));
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("catalogVersion",version); result.put("currentGenre",current.dto());
        result.put("current",page(currentItems,currentPage,pageSize)); result.put("related",page(relatedItems,relatedPage,pageSize)); result.put("relatedGenres",relatedGenres);
        return result;
    }
    private static Map<String,Object> page(List<Map<String,Object>> rows,int page,int size) {
        int from=Math.min((page-1)*size,rows.size()), to=Math.min(from+size,rows.size());
        String state=rows.isEmpty()?"NO_ELIGIBLE_ARTICLES":from==rows.size()?"PAGE_OUT_OF_RANGE":"ITEMS";
        return Map.of("items",List.copyOf(rows.subList(from,to)),"listState",state,"page",page,"pageSize",size,"hasMore",to<rows.size());
    }
}
