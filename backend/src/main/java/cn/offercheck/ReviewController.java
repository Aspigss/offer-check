package cn.offercheck;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reviews")
class ReviewController {
    private final ReviewStore reviews;
    ReviewController(ReviewStore reviews) { this.reviews = reviews; }

    @GetMapping
    List<ReviewStore.Review> list(@RequestAttribute Account actor) { return reviews.list(actor); }

    @GetMapping("/signals")
    ReviewStore.Signals signals(@RequestAttribute Account actor) { return reviews.signals(actor); }

    @PostMapping
    ReviewStore.Review submit(@RequestAttribute Account actor, @RequestBody ReviewStore.Request input) {
        return reviews.submit(actor, input);
    }

    @PostMapping("/{id}/reply")
    void reply(@RequestAttribute Account actor, @PathVariable long id, @RequestBody ReviewStore.Response reply) {
        reviews.reply(actor, id, reply);
    }

    @PostMapping("/{id}/read")
    void read(@RequestAttribute Account actor, @PathVariable long id) { reviews.markRead(actor, id); }

    @DeleteMapping("/{id}")
    void remove(@RequestAttribute Account actor, @PathVariable long id) { reviews.withdraw(actor, id); }
}
