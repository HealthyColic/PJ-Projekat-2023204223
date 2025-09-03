package rs.ac.singidunum.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import rs.ac.singidunum.entity.Cart;
import rs.ac.singidunum.service.CartService;

import java.util.List;

@RestController
@CrossOrigin
@RequiredArgsConstructor
@RequestMapping(path = "/api/cart")
public class CartController {

    private final CartService service;

    @GetMapping
    public List<Cart> getCarts() {
        return service.getCarts();
    }

    @GetMapping(path = "/{id}")
    public ResponseEntity<Cart> getCartById(@PathVariable Integer id) {
        return ResponseEntity.of(service.getCartById(id));
    }

    @GetMapping("/customer/{id}")
    public List<Cart> getCartForCustomer(@PathVariable Integer id) {
        return service.getCartsByCustomerId(id);
    }

    @PostMapping
    public ResponseEntity<Cart> createCart(@RequestBody Cart item) {
        Cart saved = service.createCart(item); // sada vraća sačuvani objekat
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping(path = "/{id}")
    public ResponseEntity<Cart> updateCart(@PathVariable Integer id, @RequestBody Cart item) {
        Cart saved = service.updateCart(id, item);
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping(path = "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCart(@PathVariable Integer id) {
        service.deleteCart(id);
    }
}
