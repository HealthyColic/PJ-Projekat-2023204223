package rs.ac.singidunum.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rs.ac.singidunum.entity.Orders;

@Repository
public interface OrdersRepository extends JpaRepository<Orders, Integer> {

    // Sve aktivne (soft-delete)
    List<Orders> findAllByDeletedAtIsNull();

    // Sve za kupca (bez soft-delete filtera)
    List<Orders> findByCustomerId(Integer customerId);

    // Jedna po ID (bez soft-delete filtera)
    Optional<Orders> findByIdAndDeletedAtIsNull(Integer id);

    // Sve za kupca (sa soft-delete filterom) — PREPORUKA koristiti u servisu
    List<Orders> findAllByCustomerIdAndDeletedAtIsNull(Integer customerId);

    // Jedna porudžbina po ID + kupac + bez obrisanih (korisno ako budeš tražio detalj)
    Optional<Orders> findByIdAndCustomerIdAndDeletedAtIsNull(Integer id, Integer customerId);
}
