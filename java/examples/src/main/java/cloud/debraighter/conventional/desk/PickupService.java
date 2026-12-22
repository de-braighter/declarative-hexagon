package cloud.debraighter.conventional.desk;

import cloud.debraighter.conventional.library.ApiException;
import java.util.List;

class PickupService {
  private final PickupRepository repository;
  private final PickupEvents events;

  PickupService(PickupRepository repository, PickupEvents events) {
    this.repository = repository;
    this.events = events;
  }

  List<Pickup> list(PickupStatus status) {
    return repository.findAll(status);
  }

  void expect(Pickup pickup) {
    repository.insert(pickup);
  }

  Pickup get(String id) {
    return repository.findById(id).orElseThrow(() -> ApiException.notFound(id));
  }

  Pickup collect(String id) {
    return move(id, PickupStatus.WAITING, PickupStatus.COLLECTED);
  }

  Pickup giveBack(String id) {
    Pickup returned = move(id, PickupStatus.COLLECTED, PickupStatus.RETURNED);
    events.returned(returned);
    return returned;
  }

  private Pickup move(String id, PickupStatus from, PickupStatus to) {
    Pickup pickup = get(id);
    if (pickup.status() != from) {
      throw new ApiException(409, "Not allowed in state " + pickup.status().text());
    }
    repository.updateStatus(id, to);
    return pickup.with(id, to);
  }
}
