package rs.ac.singidunum.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import rs.ac.singidunum.entity.Orders;
import rs.ac.singidunum.service.OrdersService;

import java.util.List;

@RestController
@CrossOrigin
@RequiredArgsConstructor
@RequestMapping(path = "/api/orders")
public class OrdersController {

    private final OrdersService service;

    /**
     * Umesto da vraćamo SVE porudžbine, dozvoli samo listanje po customerId.
     * Primeri:
     *  - GET /api/orders?customerId=2
     *  - (ili koristi /api/orders/customer/{customerId} ispod)
     */
    @GetMapping
    public ResponseEntity<?> getOrders(
            @RequestParam(name = "customerId", required = false) Integer customerId
    ) {
        if (customerId == null) {
            // Bez customerId — nema listanja svih porudžbina (korisnik vidi samo svoje)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        List<Orders> list = service.getOrdersByCustomerId(customerId);
        return ResponseEntity.ok(list);
    }

    // Eksplicitna ruta po kupcu (ostaje)
    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<Orders>> getOrdersByCustomerId(@PathVariable Integer customerId) {
        List<Orders> orders = service.getOrdersByCustomerId(customerId);
        return ResponseEntity.ok(orders);
    }

    // === Napomena ===
    // Ovaj endpoint vraća jednu porudžbinu po ID bez provere kupca.
    // Ako želiš i ovo da “zaključaš”, uvedi: GET /api/orders/customer/{customerId}/{id}
    // i u servisu koristi repo.findByIdAndCustomerIdAndDeletedAtIsNull(id, customerId).
    @GetMapping(path = "/{id}")
    public ResponseEntity<Orders> getOrdersById(@PathVariable Integer id) {
        return ResponseEntity.of(service.getOrderById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void createOrder(@RequestBody Orders orders) {
        service.createOrder(orders);
    }

    @PutMapping(path = "/{id}/pay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void payOrder(@PathVariable Integer id) {
        service.payOrder(id);
    }

    @PostMapping("/from-cart")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void createOrdersFromCart(@RequestParam Integer customerId) {
        service.createOrdersFromCart(customerId);
    }

    @PutMapping(path = "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void createOrder(@PathVariable Integer id, @RequestBody Orders orders) {
        service.updateOrder(id, orders);
    }

    @DeleteMapping(path = "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOrder(@PathVariable Integer id) {
        service.deleteOrder(id);
    }
}
