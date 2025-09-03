package rs.ac.singidunum.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import rs.ac.singidunum.entity.Cart;
import rs.ac.singidunum.entity.Customer;
import rs.ac.singidunum.repo.CartRepository;
import rs.ac.singidunum.repo.CustomerRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final CustomerRepository customerRepository;

    public List<Cart> getCarts() {
        return cartRepository.findAllByDeletedAtIsNull();
    }

    public Optional<Cart> getCartById(Integer id) {
        return cartRepository.findByIdAndDeletedAtIsNull(id);
    }

    // korpa samo za jednog kupca
    public List<Cart> getCartsByCustomerId(Integer customerId) {
        return cartRepository.findAllByCustomerIdAndDeletedAtIsNull(customerId);
    }

    // NOVO: vraća sačuvani Cart i garantuje FK na postojeći Customer
    public Cart createCart(Cart model) {
        if (model == null || model.getCustomer() == null || model.getCustomer().getId() == null) {
            throw new IllegalArgumentException("Customer id is required");
        }

        // validiraj da kupac postoji
        Customer customer = customerRepository.findById(model.getCustomer().getId())
                .orElseThrow(() -> new IllegalArgumentException("Customer not found"));

        // opcioni anti-dup (isti proizvod već u korpi tog kupca)
        if (model.getProductId() != null) {
            var dup = cartRepository.findByCustomerIdAndProductIdAndDeletedAtIsNull(customer.getId(), model.getProductId());
            if (dup.isPresent()) {
                // možeš: ili vratiti postojeći, ili povećati količinu, ili baciti izuzetak
                // ovde vraćamo postojeći item (ne kreiramo novi)
                return dup.get();
            }
        }

        Cart cart = new Cart();
        cart.setCustomer(customer);
        cart.setProductId(model.getProductId());
        cart.setProductName(model.getProductName());
        cart.setPrice(model.getPrice());
        cart.setCreatedAt(LocalDateTime.now());
        cart.setUpdatedAt(null);
        cart.setDeletedAt(null);

        return cartRepository.save(cart);
    }

    public Cart updateCart(Integer id, Cart model) {
        Cart cart = this.getCartById(id).orElseThrow();

        if (model.getProductId() != null) cart.setProductId(model.getProductId());
        if (model.getProductName() != null) cart.setProductName(model.getProductName());
        if (model.getPrice() != null) cart.setPrice(model.getPrice());

        if (model.getCustomer() != null && model.getCustomer().getId() != null) {
            // validiraj novog kupca (ako se menja)
            Customer customer = customerRepository.findById(model.getCustomer().getId())
                    .orElseThrow(() -> new IllegalArgumentException("Customer not found"));
            cart.setCustomer(customer);
        }

        cart.setUpdatedAt(LocalDateTime.now());
        return cartRepository.save(cart);
    }

    public void deleteCart(Integer id) {
        Cart cart = this.getCartById(id).orElseThrow();
        cart.setDeletedAt(LocalDateTime.now());
        cartRepository.save(cart);
    }
}
