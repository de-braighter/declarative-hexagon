// The way of an order, from submitted to rejected, with the reason. A part of this application's own.
const STEPS = [
  ["SUBMITTED", "Eingereicht"],
  ["REJECTED", "Abgelehnt"],
];

class OrderWay extends HTMLElement {
  connectedCallback() {
    const reached = STEPS.findIndex(([status]) => status === this.item?.status);
    const list = document.createElement("ol");
    list.className = "order-way";
    for (const [at, [, words]] of STEPS.entries()) {
      const step = document.createElement("li");
      step.textContent = words;
      if (at <= reached) step.classList.add("reached");
      if (at === reached) step.setAttribute("aria-current", "step");
      list.append(step);
    }
    const heading = document.createElement("h2");
    heading.textContent = "Weg der Bestellung";
    const reason = this.item?.rejectionReason && document.createElement("p");
    if (reason) reason.textContent = `Grund: ${this.item.rejectionReason}`;
    this.replaceChildren(heading, list, ...(reason ? [reason] : []));
  }
}

customElements.define("order-way", OrderWay);
