(function () {
  if (!window.BMB_AUTH.requireAuth("index.html")) return;

  const pendingRaw = sessionStorage.getItem("bmb_pending_transaction");
  let transaction;
  try {
    transaction = pendingRaw ? JSON.parse(pendingRaw) : null;
  } catch {
    transaction = null;
  }
  if (!transaction || !transaction.transactionId || !transaction.type) {
    window.location.replace("dashboard.html");
    return;
  }
  window.BMB_AUTH.enforceHomeOnHistory();

  const setText = (element, value) => {
    element.textContent = value == null || value === "" ? "—" : String(value);
  };
  const formatINR = value => `₹${Number(value).toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  })}`;
  const formatTime = value => new Date(value).toLocaleString("en-IN");
  let result = null;

  function appendDetail(list, label, value) {
    const row = document.createElement("div");
    const term = document.createElement("dt");
    const description = document.createElement("dd");
    term.textContent = label;
    description.textContent = value == null || value === "" ? "—" : String(value);
    row.append(term, description);
    list.appendChild(row);
  }

  const paymentDetails = document.getElementById("paymentDetails");
  appendDetail(paymentDetails, "Transaction type", transaction.type);
  appendDetail(paymentDetails, "Transaction ID", transaction.transactionId);
  appendDetail(paymentDetails, "From account", transaction.sourceAccountId);
  appendDetail(paymentDetails, "To / recipient account", transaction.destinationAccountId);
  appendDetail(paymentDetails, "Amount", formatINR(transaction.amount));
  appendDetail(paymentDetails, "Channel", transaction.channel);

  document.getElementById("cancelPayment").addEventListener("click", () => {
    sessionStorage.removeItem("bmb_pending_transaction");
    window.location.replace("dashboard.html");
  });

  document.getElementById("confirmPayment").addEventListener("click", async event => {
    const button = event.currentTarget;
    const error = document.getElementById("paymentError");
    button.disabled = true;
    button.textContent = "Processing…";
    error.textContent = "";
    try {
      result = await window.BMB_API.createTransaction(transaction);
      sessionStorage.removeItem("bmb_pending_transaction");
      renderReceipt(result);
      document.getElementById("receiptPanel").hidden = false;
      button.hidden = true;
      document.getElementById("cancelPayment").textContent = "Back to dashboard";
    } catch (requestError) {
      error.textContent = requestError.message;
      button.disabled = false;
      button.textContent = "Try again";
    }
  });

  function renderReceipt(outcome) {
    const details = document.getElementById("receiptDetails");
    details.replaceChildren();
    appendDetail(details, "Bank", "BMB Banking Engine (demo)");
    appendDetail(details, "Transaction ID", outcome.transactionId);
    appendDetail(details, "Type", outcome.type);
    appendDetail(details, "Sender account", outcome.sourceAccountId);
    appendDetail(details, "Receiver account", outcome.destinationAccountId);
    appendDetail(details, "Receiver name", outcome.receiverName);
    appendDetail(details, "Receiver branch code", outcome.receiverBranchCode);
    appendDetail(details, "Amount", formatINR(outcome.amount));
    appendDetail(details, "Status", outcome.status);
    appendDetail(details, "Date", formatTime(outcome.completedAt || outcome.createdAt));
    appendDetail(details, "Initiated by", outcome.initiatedBy);
    appendDetail(details, "Result", outcome.reason || "Transaction completed");
    const status = document.getElementById("receiptStatus");
    status.className = `status-badge ${outcome.status === "SUCCESS" ? "success" : "failed"}`;
    status.textContent = outcome.status;
  }

  document.getElementById("downloadReceipt").addEventListener("click", () => {
    if (!result) return;
    const lines = [
      "BMB Banking Engine — Demo Receipt",
      "Not a bank-issued document",
      `Transaction ID: ${result.transactionId}`,
      `Type: ${result.type}`,
      `Sender account: ${result.sourceAccountId || "—"}`,
      `Receiver account: ${result.destinationAccountId || "—"}`,
      `Receiver name: ${result.receiverName || "—"}`,
      `Receiver branch code: ${result.receiverBranchCode || "—"}`,
      `Amount: ${formatINR(result.amount)}`,
      `Status: ${result.status}`,
      `Date: ${formatTime(result.completedAt || result.createdAt)}`,
      `Initiated by: ${result.initiatedBy}`,
      `Result: ${result.reason || "Transaction completed"}`
    ];
    const receipt = new Blob([lines.join("\r\n")], { type: "text/plain;charset=utf-8" });
    const url = URL.createObjectURL(receipt);
    const link = document.createElement("a");
    link.href = url;
    link.download = `BMB-demo-receipt-${result.transactionId}.txt`;
    link.click();
    URL.revokeObjectURL(url);
  });
})();
