window.BMB_SEED = Object.freeze({
  roleExamples: {
    LEADER: "LDR001",
    ADMIN_HEAD: "ADM001",
    MANAGER: "MGR001",
    CUSTOMER: "CUS001"
  },
  permissions: {
    LEADER: { dashboard: true, runTests: true, approveProfiles: true, channels: ["ATM", "INTERNET", "MOBILE", "BRANCH", "ALL"] },
    ADMIN_HEAD: { dashboard: true, runTests: true, approveProfiles: false, channels: ["ATM", "INTERNET", "MOBILE", "BRANCH"] },
    MANAGER: { dashboard: true, runTests: false, approveProfiles: false, channels: ["ATM", "INTERNET", "MOBILE", "BRANCH"] },
    CUSTOMER: { dashboard: false, runTests: false, approveProfiles: false, channels: ["INTERNET", "MOBILE"] }
  },
  testCases: [
    { id: "TC01", name: "Concurrent Withdrawal Safety", desc: "Two withdrawals compete for one account; its balance cannot become negative.", category: "Concurrency" },
    { id: "TC02", name: "Idempotency Check", desc: "Repeating the same transaction ID returns its original result without a second balance change.", category: "Idempotency" },
    { id: "TC03", name: "Negative Balance Prevention", desc: "A withdrawal larger than the account balance is rejected.", category: "Integrity" },
    { id: "TC04", name: "Transfer Atomicity", desc: "A transfer debits and credits accounts as a single database transaction.", category: "Transaction" },
    { id: "TC05", name: "Duplicate Transaction Rejection", desc: "Reusing an ID for a different request is rejected without side effects.", category: "Idempotency" },
    { id: "TC06", name: "Inactive Account Rejection", desc: "An operation on an inactive account is rejected.", category: "Validation" },
    { id: "TC07", name: "Deadlock-Free Transfer Order", desc: "Opposing transfers lock accounts in deterministic order.", category: "Concurrency" },
    { id: "TC08", name: "Audit Trail Completeness", desc: "Every transaction outcome has an audit record.", category: "Observability" },
    { id: "TC09", name: "High-Volume 5k Batch", desc: "A bounded worker pool processes a 5,000-transaction batch.", category: "Performance" },
    { id: "TC10", name: "Rollback on Mid-Failure", desc: "An unexpected failure rolls back both monetary updates.", category: "Transaction" }
  ]
});
