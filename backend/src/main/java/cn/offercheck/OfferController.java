package cn.offercheck;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/offers")
class OfferController {
    private final OfferStore offers;
    OfferController(OfferStore offers) { this.offers = offers; }

    @GetMapping
    List<OfferStore.Summary> list(@RequestAttribute Account actor) { return offers.list(actor); }

    @GetMapping("/{id}")
    OfferStore.Detail get(@RequestAttribute Account actor, @PathVariable long id) {
        return offers.get(actor, id);
    }

    @PostMapping
    OfferStore.Detail create(@RequestAttribute Account actor, @RequestBody OfferStore.Input input) {
        return offers.create(actor, input);
    }

    @PutMapping("/{id}")
    OfferStore.Detail edit(@RequestAttribute Account actor, @PathVariable long id, @RequestBody OfferStore.Input input) {
        return offers.edit(actor, id, input);
    }

    @DeleteMapping("/{id}")
    void delete(@RequestAttribute Account actor, @PathVariable long id, @RequestParam int version) {
        offers.remove(actor, id, version);
    }

    @PutMapping("/{id}/confirmations/{key}")
    OfferStore.Detail confirm(@RequestAttribute Account actor, @PathVariable long id, @PathVariable String key,
                              @RequestBody OfferStore.Resolution input) {
        return offers.confirm(actor, id, key, input);
    }

    @DeleteMapping("/{id}/confirmations/{key}")
    OfferStore.Detail reopen(@RequestAttribute Account actor, @PathVariable long id, @PathVariable String key,
                             @RequestParam int version) {
        return offers.reopen(actor, id, key, version);
    }
}
