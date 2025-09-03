package rs.ac.singidunum.controller;

import rs.ac.singidunum.csfloat.CsfloatApiClient;
import rs.ac.singidunum.dto.SkinDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@CrossOrigin
@RequestMapping("/api/skins")
public class SkinsController {

    private static final Logger log = LoggerFactory.getLogger(SkinsController.class);

    private final CsfloatApiClient client;

    public SkinsController(CsfloatApiClient client) {
        this.client = client;
    }

    private static final int UPSTREAM_LIMIT = 50;
    // SMANJENO: manje skeniranja da ne dobijemo 429
    private static final int MAX_SCAN_PAGES = 8;
    private static final long INTER_PAGE_SLEEP_MS = 350;

    @GetMapping("/_debug/probe")
    public Map<String, Object> probe() {
        return client.probeOnce();
    }

    @GetMapping("/categories")
    public List<String> categories() {
        return CATEGORIES;
    }

    // GET /api/skins?page=0&limit=24&sortBy=most_recent[&category=Rifles][&fresh=false]
    @GetMapping
    public List<SkinDto> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "24") int limit,
            @RequestParam(defaultValue = "most_recent") String sortBy,
            @RequestParam(required = false) String category,
            // DEFAULT sada false – koristi keš kad god može
            @RequestParam(defaultValue = "false") boolean fresh
    ) {
        if (limit > 50) limit = 50;

        // --- Bez kategorije: fallback ako je prazno ---
        if (category == null || category.isBlank()) {
            List<SkinDto> data = client.getListings(page, limit, sortBy, fresh);
            if (data.isEmpty()) {
                // probaj drugi sort
                if (!"best_deal".equals(sortBy)) {
                    data = client.getListings(page, limit, "best_deal", false);
                }
                // ako i dalje prazno i nije prva strana -> probaj page=0
                if (data.isEmpty() && page > 0) {
                    data = client.getListings(0, limit, "best_deal", false);
                }
            }
            if (data.isEmpty()) {
                log.warn("Root list empty (page={}, limit={}, sortBy={}, fresh={})", page, limit, sortBy, fresh);
            }
            return data;
        }

        // --- Sa kategorijom: skeniraj manje i sporije, koristi keš ---
        final String cat = normalize(category);
        List<SkinDto> out = scanCategory(cat, page, limit, sortBy, false);
        if (out.isEmpty() && !"best_deal".equals(sortBy)) {
            out = scanCategory(cat, page, limit, "best_deal", false);
        }
        if (out.isEmpty() && page > 0) {
            out = scanCategory(cat, 0, limit, "best_deal", false);
        }
        if (out.isEmpty()) {
            log.warn("Category '{}' empty (page={}, limit={}, sortBy={}, fresh={})",
                    cat, page, limit, sortBy, fresh);
        }
        return out;
    }

    private List<SkinDto> scanCategory(String cat, int page, int limit, String sortBy, boolean fresh){
        int toSkip = page * limit;
        int upstreamPage = 0, scanned = 0, skipLeft = toSkip;
        List<SkinDto> out = new ArrayList<>(limit);

        while (out.size() < limit && scanned < MAX_SCAN_PAGES) {
            // OVDE uvek fresh=false (keširaj stranice dok “šetaš”)
            List<SkinDto> chunk = client.getListings(upstreamPage, UPSTREAM_LIMIT, sortBy, false);
            if (chunk == null || chunk.isEmpty()) break; // ne forsiraj dalje – moguće 429

            for (SkinDto s : chunk) {
                if (!matchesCategory(s, cat)) continue;
                if (skipLeft > 0) { skipLeft--; continue; }
                out.add(s);
                if (out.size() == limit) break;
            }
            upstreamPage++; scanned++;
            try { Thread.sleep(INTER_PAGE_SLEEP_MS); } catch (InterruptedException ignored) {}
        }
        return out;
    }

    // -------- kategorizacija ----------
    private static final List<String> CATEGORIES = List.of(
            "Knives", "Gloves", "Rifles", "Pistols", "SMGs", "Shotguns", "Stickers"
    );
    private static final Set<String> RIFLES = set("ak-47","aug","famas","galil ar","m4a4","m4a1-s","sg 553","ssg 08","awp","scar-20","g3sg1");
    private static final Set<String> PISTOLS = set("usp-s","glock-18","p250","p2000","five-seven","cz75-auto","tec-9","dual berettas","desert eagle","r8 revolver");
    private static final Set<String> SMGS = set("mac-10","mp5-sd","mp7","mp9","p90","pp-bizon","ump-45");
    private static final Set<String> SHOTGUNS = set("mag-7","nova","sawed-off","xm1014");

    private static Set<String> set(String... xs){ return new HashSet<>(Arrays.asList(xs)); }
    private static boolean inAny(String name, Set<String> tokens){ for (String t : tokens) if (name.contains(t)) return true; return false; }
    private static String normalize(String s){ return s.toLowerCase(Locale.ROOT).trim(); }

    private static boolean matchesCategory(SkinDto s, String categoryLower){
        String name = (s.marketHashName() != null ? s.marketHashName() :
                       s.itemName() != null ? s.itemName() : "").toLowerCase(Locale.ROOT);
        switch (categoryLower) {
            case "knives":        return name.contains("knife") || name.contains("★");
            case "gloves":        return name.contains("gloves");
            case "rifles":        return inAny(name, RIFLES);
            case "pistols":       return inAny(name, PISTOLS);
            case "smgs":          return inAny(name, SMGS);
            case "shotguns":      return inAny(name, SHOTGUNS);
            case "stickers":      return name.startsWith("sticker |") || name.contains("sticker |");
            default:              return true;
        }
    }
}
