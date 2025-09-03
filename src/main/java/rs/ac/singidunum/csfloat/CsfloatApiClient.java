package rs.ac.singidunum.csfloat;

import rs.ac.singidunum.dto.SkinDto;
import rs.ac.singidunum.entity.CsfloatCache;
import rs.ac.singidunum.repo.CsfloatCacheRepo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class CsfloatApiClient {

    private static final Logger log = LoggerFactory.getLogger(CsfloatApiClient.class);

    private final String baseUrl; // normalizovano na .../api/v1
    private final String apiKey;
    private final RestTemplate rest = new RestTemplate();
    private final ObjectMapper om = new ObjectMapper();
    private final CsfloatCacheRepo cacheRepo;

    public CsfloatApiClient(
            @Value("${csfloat.api.base-url}") String baseUrlProp,
            @Value("${csfloat.api.key}") String apiKey,
            CsfloatCacheRepo cacheRepo
    ) {
        this.baseUrl = normalizeBase(baseUrlProp);
        this.apiKey  = apiKey;
        this.cacheRepo = cacheRepo;
        log.info("CSFloat base-url normalized to: {}", this.baseUrl);
    }

    // memorijski svež/stale keš
    private static final long FRESH_TTL_MS = Duration.ofSeconds(30).toMillis();
    private static final long STALE_MEM_TTL_MS = Duration.ofMinutes(10).toMillis();
    // DB stale keš – koliko dugo prihvatamo “ustajale” podatke iz baze
    private static final long STALE_DB_TTL_MS  = Duration.ofHours(12).toMillis();
    // cooldown posle 429 (ne udaraj upstream neko vreme)
    private static final long COOLDOWN_MS = Duration.ofMinutes(2).toMillis();

    private static class MemEntry {
        final long ts; final List<Map<String,Object>> data;
        MemEntry(List<Map<String,Object>> data){ this.ts=System.currentTimeMillis(); this.data=data; }
        boolean fresh(long ttl){ return System.currentTimeMillis()-ts <= ttl; }
    }
    private final Map<String, MemEntry> freshCache = new ConcurrentHashMap<>();
    private final Map<String, MemEntry> staleCache = new ConcurrentHashMap<>();
    private final Map<String, Long> cooldownUntil  = new ConcurrentHashMap<>();

    private boolean underCooldown(String url){
        Long until = cooldownUntil.get(url);
        return until != null && System.currentTimeMillis() < until;
    }
    private void startCooldown(String url){ cooldownUntil.put(url, System.currentTimeMillis()+COOLDOWN_MS); }

    public Map<String, Object> probeOnce() {
        String url = buildUrl(0, 1, "most_recent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("url", url);

        HttpHeaders h = headers();
        try {
            ResponseEntity<String> resp = rest.exchange(url, HttpMethod.GET, new HttpEntity<>(h), String.class);
            String json = resp.getBody();
            List<Map<String,Object>> parsed = parseListingsJson(json);

            out.put("status", resp.getStatusCodeValue());
            out.put("rawLength", json == null ? 0 : json.length());
            out.put("parsedSize", parsed.size());
            out.put("sample", parsed.isEmpty() ? null : parsed.get(0));
        } catch (HttpStatusCodeException ex) {
            out.put("status", ex.getRawStatusCode());
            out.put("errorBody", safe(ex.getResponseBodyAsString()));
        } catch (Exception ex) {
            out.put("status", "client-error");
            out.put("error", ex.toString());
        }
        return out;
    }

    public List<SkinDto> getListings(int page, int limit, String sortBy, boolean fresh) {
        String url = buildUrl(page, limit, sortBy);

        // 1) memorijski svež keš (ako fresh=false)
        if (!fresh) {
            MemEntry me = freshCache.get(url);
            if (me != null && me.fresh(FRESH_TTL_MS)) {
                return mapToDto(me.data);
            }
        }

        // 2) ako smo pod cooldown-om → posluži cache/DB
        if (underCooldown(url)) {
            List<SkinDto> fromCache = fallbackFromCaches(url);
            if (!fromCache.isEmpty()) return fromCache;
            // pod cooldown-om, a nema ni keša → prazno
            log.warn("Under cooldown & no cache for {}", url);
            return List.of();
        }

        // 3) pokušaj upstream sa retry-jem
        HttpHeaders h = headers();
        final int MAX_ATTEMPTS = 4;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                ResponseEntity<String> resp = rest.exchange(url, HttpMethod.GET, new HttpEntity<>(h), String.class);
                String json = resp.getBody();

                List<Map<String,Object>> api = parseListingsJson(json);

                // zapamti u memoriji i u bazi
                freshCache.put(url, new MemEntry(api));
                staleCache.put(url, new MemEntry(api));
                upsertDb(url, json);

                return mapToDto(api);

            } catch (HttpStatusCodeException ex) {
                int code = ex.getRawStatusCode();
                String body = safe(ex.getResponseBodyAsString());
                log.warn("CSFloat HTTP {} on {} (attempt {}/{}): {}", code, url, attempt, MAX_ATTEMPTS, body);

                if (code == 429) { // rate limit – odmah cooldown
                    startCooldown(url);
                }

                if ((code == 429 || code >= 500) && attempt < MAX_ATTEMPTS) {
                    sleep(backoffMs(attempt));
                    continue;
                }
                break; // 4xx bez smisla za retry

            } catch (RestClientException ex) {
                log.warn("CSFloat client error on {} (attempt {}/{}): {}", url, attempt, MAX_ATTEMPTS, ex.toString());
                if (attempt < MAX_ATTEMPTS) { sleep(backoffMs(attempt)); continue; }
                break;

            } catch (Exception ex) {
                log.warn("CSFloat parse error on {} (attempt {}/{}): {}", url, attempt, MAX_ATTEMPTS, ex.toString());
                if (attempt < MAX_ATTEMPTS) { sleep(backoffMs(attempt)); continue; }
                break;
            }
        }

        // 4) upstream je propao → probaj memorijski stale pa DB
        List<SkinDto> fromCache = fallbackFromCaches(url);
        if (!fromCache.isEmpty()) return fromCache;

        return List.of();
    }

    private List<SkinDto> fallbackFromCaches(String url) {
        // memorijski stale
        MemEntry se = staleCache.get(url);
        if (se != null && se.fresh(STALE_MEM_TTL_MS)) {
            log.warn("Returning STALE-MEM data for {}", url);
            return mapToDto(se.data);
        }
        // DB stale
        return fallbackFromDb(url);
    }

    private List<SkinDto> fallbackFromDb(String url) {
        return cacheRepo.findById(url).map(row -> {
            long age = System.currentTimeMillis() - row.getSavedAt();
            if (age <= STALE_DB_TTL_MS) {
                try {
                    List<Map<String,Object>> api = parseListingsJson(row.getJson());
                    log.warn("Returning STALE-DB data (age {} ms) for {}", age, url);
                    // upiši i u memorijski stale da sledeći put bude brže
                    staleCache.put(url, new MemEntry(api));
                    return mapToDto(api);
                } catch (Exception e) {
                    log.warn("Failed to parse DB cached JSON for {}: {}", url, e.toString());
                }
            }
            return List.<SkinDto>of();
        }).orElse(List.of());
    }

    private void upsertDb(String url, String json) {
        try {
            CsfloatCache row = new CsfloatCache(url, json, System.currentTimeMillis());
            cacheRepo.save(row);
        } catch (Exception e) {
            log.warn("Failed to save CSFloat cache to DB for {}: {}", url, e.toString());
        }
    }

    // --- helpers ---

    private HttpHeaders headers() {
        HttpHeaders h = new HttpHeaders();
        h.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        h.set(HttpHeaders.AUTHORIZATION, apiKey);
        h.set(HttpHeaders.USER_AGENT, "MyOnlineStore/1.0");
        return h;
    }

    private String buildUrl(int page, int limit, String sortBy) {
        return UriComponentsBuilder.fromHttpUrl(baseUrl)
                .path("/listings")
                .queryParam("page", page)
                .queryParam("limit", limit)
                .queryParam("sort_by", sortBy)
                .build(false)
                .toUriString();
    }

    private static String normalizeBase(String raw) {
        String b = (raw == null ? "" : raw.trim());
        if (b.endsWith("/")) b = b.substring(0, b.length()-1);
        if (!b.contains("/api")) b = b + "/api/v1";
        if (b.endsWith("/api")) b = b + "/v1";
        if (b.endsWith("/v1") && !b.contains("/api/")) b = b.replace("/v1", "/api/v1");
        return b;
    }

    private final TypeReference<List<Map<String,Object>>> LIST_OF_MAP = new TypeReference<>(){};

    private List<Map<String,Object>> parseListingsJson(String json) throws Exception {
        if (json == null || json.isBlank()) return List.of();

        JsonNode root = om.readTree(json);

        if (root.isArray()) {
            return om.readValue(json, LIST_OF_MAP);
        }
        if (root.isObject()) {
            String[] keys = {"listings","data","results","items","rows"};
            for (String k : keys) {
                JsonNode arr = root.get(k);
                if (arr != null && arr.isArray()) {
                    return om.convertValue(arr, LIST_OF_MAP);
                }
            }
            Iterator<Map.Entry<String, JsonNode>> it = root.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                if (e.getValue().isArray()) {
                    return om.convertValue(e.getValue(), LIST_OF_MAP);
                }
            }
        }
        return List.of();
    }

    private static String safe(String s){ return s == null ? "" : s.replaceAll("[\\r\\n]+"," "); }
    private static long backoffMs(int attempt) {
        long[] steps = {300, 700, 1200, 2000};
        long base = steps[Math.min(attempt - 1, steps.length - 1)];
        long jitter = (long) (Math.random() * 120);
        return base + jitter;
    }
    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }

    private static List<SkinDto> mapToDto(List<Map<String, Object>> api) {
        final String STEAM_ECON_IMAGE_BASE = "https://steamcommunity-a.akamaihd.net/economy/image/";
        List<SkinDto> out = new ArrayList<>(api.size());
        for (Map<String, Object> listing : api) {
            String id = (String) listing.get("id");
            Number price = (Number) listing.get("price");
            Map<String, Object> item = (Map<String, Object>) listing.getOrDefault("item", Map.of());

            String marketHashName = val(item, "market_hash_name");
            String itemName       = val(item, "item_name");
            String wearName       = val(item, "wear_name");
            String iconUrlRaw     = val(item, "icon_url");
            Integer defIndex      = asInt(item.get("def_index"));
            Integer paintIndex    = asInt(item.get("paint_index"));
            Integer paintSeed     = asInt(item.get("paint_seed"));
            Double floatValue     = asDouble(item.get("float_value"));

            String imageUrl = iconUrlRaw != null ? STEAM_ECON_IMAGE_BASE + iconUrlRaw : null;

            out.add(new SkinDto(
                    id,
                    price != null ? price.longValue() : null,
                    itemName != null ? itemName : marketHashName,
                    wearName,
                    marketHashName,
                    imageUrl,
                    defIndex,
                    paintIndex,
                    paintSeed,
                    floatValue
            ));
        }
        return out;
    }

    private static String val(Map<String,Object> m, String key){ Object v = m.get(key); return v == null ? null : String.valueOf(v); }
    private static Integer asInt(Object o){ return (o instanceof Number n) ? n.intValue() : null; }
    private static Double asDouble(Object o){ return (o instanceof Number n) ? n.doubleValue() : null; }
}
