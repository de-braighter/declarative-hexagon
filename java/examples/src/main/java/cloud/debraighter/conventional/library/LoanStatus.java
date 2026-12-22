package cloud.debraighter.conventional.library;

import java.util.Optional;

enum LoanStatus {
  REQUESTED, ACTIVE, REJECTED, RETURNED;

  String text() {
    return name().toLowerCase();
  }

  static Optional<LoanStatus> of(String text) {
    for (LoanStatus status : values()) {
      if (status.text().equals(text)) return Optional.of(status);
    }
    return Optional.empty();
  }
}
