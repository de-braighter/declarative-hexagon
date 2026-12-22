package cloud.debraighter.conventional.library;

record Loan(String id, String bookId, String memberId, long days, LoanStatus status) {
  Loan with(String id, LoanStatus status) {
    return new Loan(id, bookId, memberId, days, status);
  }
}
