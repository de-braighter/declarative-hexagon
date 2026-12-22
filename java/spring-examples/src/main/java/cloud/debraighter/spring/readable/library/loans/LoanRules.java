package cloud.debraighter.spring.readable.library.loans;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** The business rule of the library. It is all the handwritten code there is. */
@Component
class LoanRules implements AtMostFourWeeks {
  @Override
  public Loan apply(Loan loan) {
    if (loan.days() > 28) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A loan runs for at most 28 days");
    }
    return loan;
  }
}
