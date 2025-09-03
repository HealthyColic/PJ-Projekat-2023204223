package rs.ac.singidunum.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "csfloat_cache")
public class CsfloatCache {

    @Id
    @Column(length = 512, nullable = false)
    private String url;                 // ključ = pun URL ka CSFloat-u

    @Lob
    @Column(nullable = false)
    private String json;                // sirovi JSON kao string

    @Column(nullable = false)
    private long savedAt;               // epoch millis

    public CsfloatCache() {}

    public CsfloatCache(String url, String json, long savedAt) {
        this.url = url;
        this.json = json;
        this.savedAt = savedAt;
    }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getJson() { return json; }
    public void setJson(String json) { this.json = json; }
    public long getSavedAt() { return savedAt; }
    public void setSavedAt(long savedAt) { this.savedAt = savedAt; }
}
