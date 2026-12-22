package cloud.debraighter.conventional.desk;

import java.util.Optional;

enum PickupStatus {
  WAITING, COLLECTED, RETURNED;

  String text() {
    return name().toLowerCase();
  }

  static Optional<PickupStatus> of(String text) {
    for (PickupStatus status : values()) {
      if (status.text().equals(text)) return Optional.of(status);
    }
    return Optional.empty();
  }
}
