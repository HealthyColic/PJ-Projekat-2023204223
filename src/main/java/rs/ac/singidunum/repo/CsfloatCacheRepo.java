package rs.ac.singidunum.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.singidunum.entity.CsfloatCache;

public interface CsfloatCacheRepo extends JpaRepository<CsfloatCache, String> {
}
