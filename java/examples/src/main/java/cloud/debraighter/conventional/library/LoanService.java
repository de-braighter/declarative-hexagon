package cloud.debraighter.conventional.library;

import java.util.List;
import java.util.UUID;

class LoanService {
  private static final long LONGEST_LOAN_IN_DAYS = 28;

  private final LoanRepository repository;
  private final LoanEvents events;

  LoanService(LoanRepository repository, LoanEvents events) {
    this.repository = repository;
    this.events = events;
  }

  List<Loan> list(LoanStatus status) {
    return repository.findAll(status);
  }

  Loan request(Loan loan) {
    if (loan.days() > LONGEST_LOAN_IN_DAYS) {
      throw new ApiException(422, "A loan runs for at most " + LONGEST_LOAN_IN_DAYS + " days");
    }
    Loan requested = loan.with(UUID.randomUUID().toString(), LoanStatus.REQUESTED);
    repository.insert(requested);
    return requested;
  }

  Loan get(String id) {
    return repository.findById(id).orElseThrow(() -> ApiException.notFound(id));
  }

  Loan approve(String id) {
    Loan approved = move(id, LoanStatus.REQUESTED, LoanStatus.ACTIVE);
    events.approved(approved);
    return approved;
  }

  Loan reject(String id) {
    return move(id, LoanStatus.REQUESTED, LoanStatus.REJECTED);
  }

  Loan giveBack(String id) {
    Loan returned = move(id, LoanStatus.ACTIVE, LoanStatus.RETURNED);
    events.returned(returned);
    return returned;
  }

  private Loan move(String id, LoanStatus from, LoanStatus to) {
    Loan loan = get(id);
    if (loan.status() != from) {
      throw new ApiException(409, "Not allowed in state " + loan.status().text());
    }
    repository.updateStatus(id, to);
    return loan.with(id, to);
  }
}
