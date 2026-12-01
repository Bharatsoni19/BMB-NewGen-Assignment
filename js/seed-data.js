/**
 * BMB Seed Data – fully frontend mock
 * 100 Customers | 10 Branches | 5 Admin Heads | 3 Managers | 2 Leaders
 */
window.BMB_SEED = (function () {
  const branches = [
    { id: "BR01", name: "Mumbai Central", city: "Mumbai", code: "MUM-C" },
    { id: "BR02", name: "Delhi Connaught", city: "Delhi", code: "DEL-C" },
    { id: "BR03", name: "Bengaluru MG Road", city: "Bengaluru", code: "BLR-MG" },
    { id: "BR04", name: "Hyderabad Banjara", city: "Hyderabad", code: "HYD-B" },
    { id: "BR05", name: "Chennai T Nagar", city: "Chennai", code: "CHN-TN" },
    { id: "BR06", name: "Pune FC Road", city: "Pune", code: "PUN-FC" },
    { id: "BR07", name: "Kolkata Park Street", city: "Kolkata", code: "KOL-PS" },
    { id: "BR08", name: "Ahmedabad CG Road", city: "Ahmedabad", code: "AMD-CG" },
    { id: "BR09", name: "Jaipur MI Road", city: "Jaipur", code: "JAI-MI" },
    { id: "BR10", name: "Chandigarh Sector 17", city: "Chandigarh", code: "CHD-17" }
  ];

  // 2 Leaders (highest authority)
  const leaders = [
    { id: "LDR001", name: "Aarav Malhotra", email: "aarav.malhotra@bmb.bank", password: "Leader@2026", role: "LEADER", branchId: null },
    { id: "LDR002", name: "Priya Sharma", email: "priya.sharma@bmb.bank", password: "Leader@2026", role: "LEADER", branchId: null }
  ];

  // 5 Admin Heads
  const adminHeads = [
    { id: "ADM001", name: "Rohan Kapoor", email: "rohan.kapoor@bmb.bank", password: "Admin@2026", role: "ADMIN_HEAD", branchId: null },
    { id: "ADM002", name: "Sneha Patel", email: "sneha.patel@bmb.bank", password: "Admin@2026", role: "ADMIN_HEAD", branchId: null },
    { id: "ADM003", name: "Vikram Singh", email: "vikram.singh@bmb.bank", password: "Admin@2026", role: "ADMIN_HEAD", branchId: null },
    { id: "ADM004", name: "Ananya Reddy", email: "ananya.reddy@bmb.bank", password: "Admin@2026", role: "ADMIN_HEAD", branchId: null },
    { id: "ADM005", name: "Karan Mehta", email: "karan.mehta@bmb.bank", password: "Admin@2026", role: "ADMIN_HEAD", branchId: null }
  ];

  // 3 Managers (branch-level + operations)
  const managers = [
    { id: "MGR001", name: "Neha Gupta", email: "neha.gupta@bmb.bank", password: "Manager@2026", role: "MANAGER", branchId: "BR01" },
    { id: "MGR002", name: "Arjun Nair", email: "arjun.nair@bmb.bank", password: "Manager@2026", role: "MANAGER", branchId: "BR03" },
    { id: "MGR003", name: "Meera Iyer", email: "meera.iyer@bmb.bank", password: "Manager@2026", role: "MANAGER", branchId: "BR05" }
  ];

  // 100 Customers
  const firstNames = ["Amit","Rahul","Suresh","Rajesh","Vikas","Deepak","Sanjay","Anil","Manoj","Pankaj","Sunita","Kavita","Pooja","Nisha","Ritu","Anjali","Divya","Shreya","Isha","Tanya","Mohit","Nikhil","Gaurav","Harsh","Yash","Rohan","Kunal","Aditya","Siddharth","Varun","Ayesha","Fatima","Zara","Inaya","Sara","Aarohi","Myra","Kiara","Anaya","Diya","Kabir","Reyansh","Vihaan","Aarav","Vivaan","Advaith","Ishaan","Shaurya","Atharv","Dhruv","Krishna","Aryan","Rudra","Om","Laksh","Pranav","Arnav","Samar","Dev","Yuvraj","Kian","Neil","Ayaan","Zayn","Ibrahim","Hassan","Ali","Omar","Rehan","Farhan","Sana","Hina","Nida","Alisha","Sanya","Rhea","Mira","Ira","Aisha","Noor","Kabira","Samaira","Anvi","Pari","Riya","Sia","Amaira","Kyra","Esha","Trisha","Jiya","Navya","Shanaya","Aadhya","Avni","Sara","Anika","Hiya","Mahi","Riddhi"];
  const lastNames = ["Sharma","Patel","Singh","Reddy","Nair","Iyer","Gupta","Kapoor","Mehta","Joshi","Malhotra","Chopra","Bansal","Agarwal","Verma","Khan","Ahmed","Hussain","Ali","Siddiqui","Das","Banerjee","Mukherjee","Chatterjee","Ghosh","Rao","Naidu","Pillai","Menon","Kurup"];

  const customers = [];
  for (let i = 1; i <= 100; i++) {
    const fn = firstNames[(i - 1) % firstNames.length];
    const ln = lastNames[(i - 1) % lastNames.length];
    const branch = branches[(i - 1) % 10];
    const id = "CUS" + String(i).padStart(3, "0");
    customers.push({
      id,
      name: `${fn} ${ln}`,
      email: `${fn.toLowerCase()}.${ln.toLowerCase()}${i}@mail.com`,
      password: "Cust@" + String(1000 + i),
      role: "CUSTOMER",
      branchId: branch.id,
      accountId: "ACC" + String(1000 + i),
      balance: Math.floor(Math.random() * 450000) + 5000,
      status: Math.random() > 0.08 ? "ACTIVE" : "INACTIVE"
    });
  }

  // All staff users for login
  const staff = [...leaders, ...adminHeads, ...managers];

  // All login-able users
  const allUsers = [...staff, ...customers];

  // Role permissions
  const permissions = {
    LEADER: {
      dashboard: true,
      fullEngine: true,
      runTests: true,
      approveProfiles: true,
      viewAllBranches: true,
      channels: ["ATM", "INTERNET", "MOBILE", "BRANCH", "ALL"]
    },
    ADMIN_HEAD: {
      dashboard: true,
      fullEngine: true,
      runTests: true,
      approveProfiles: false,
      viewAllBranches: true,
      channels: ["ATM", "INTERNET", "MOBILE", "BRANCH"]
    },
    MANAGER: {
      dashboard: true,
      fullEngine: true,
      runTests: false,
      approveProfiles: false,
      viewAllBranches: false,
      channels: ["ATM", "INTERNET", "MOBILE", "BRANCH"]
    },
    CUSTOMER: {
      dashboard: false,
      fullEngine: false,
      runTests: false,
      approveProfiles: false,
      viewAllBranches: false,
      channels: ["INTERNET", "MOBILE"]
    }
  };

  // Predefined test cases (only runnable by Leader / Admin Head – investigator)
  const testCases = [
    { id: "TC01", name: "Concurrent Withdrawal Safety", desc: "Account has ₹10,000. Two threads try ₹7,000 and ₹5,000. Only one must succeed.", category: "Concurrency" },
    { id: "TC02", name: "Idempotency Check", desc: "Same transactionId submitted twice. Balance changes only once.", category: "Idempotency" },
    { id: "TC03", name: "Negative Balance Prevention", desc: "Withdrawal larger than balance must be rejected. Final balance ≥ 0.", category: "Integrity" },
    { id: "TC04", name: "Transfer Atomicity", desc: "Source debit + destination credit happen in one DB transaction or both roll back.", category: "Transaction" },
    { id: "TC05", name: "Duplicate Transaction Rejection", desc: "Second request with existing transactionId returns REJECTED without side-effects.", category: "Idempotency" },
    { id: "TC06", name: "Inactive Account Rejection", desc: "Any operation on INACTIVE account is rejected with clear reason.", category: "Validation" },
    { id: "TC07", name: "Deadlock-Free Transfer Order", desc: "Two transfers in opposite directions use deterministic lock order and complete.", category: "Concurrency" },
    { id: "TC08", name: "Audit Trail Completeness", desc: "Every SUCCESS / FAILED / REJECTED produces a matching audit record.", category: "Observability" },
    { id: "TC09", name: "High-Volume 5k Batch", desc: "Process 5,000 mixed transactions with 10 workers. No balance corruption.", category: "Performance" },
    { id: "TC10", name: "Rollback on Mid-Failure", desc: "Force failure after begin; monetary changes must roll back and status remain consistent.", category: "Transaction" }
  ];

  // Pending profile requests (for leader approval demo)
  let pendingProfiles = [
    { id: "REQ001", name: "Siddharth Rao", email: "siddharth.rao@new.com", requestedRole: "MANAGER", branchId: "BR02", status: "PENDING", createdAt: Date.now() - 86400000 }
  ];

  return {
    branches,
    leaders,
    adminHeads,
    managers,
    customers,
    staff,
    allUsers,
    permissions,
    testCases,
    getPendingProfiles: () => pendingProfiles,
    addPendingProfile: (p) => { pendingProfiles.push(p); },
    approveProfile: (id) => {
      const idx = pendingProfiles.findIndex(p => p.id === id);
      if (idx >= 0) {
        pendingProfiles[idx].status = "APPROVED";
        return pendingProfiles[idx];
      }
      return null;
    },
    rejectProfile: (id) => {
      const idx = pendingProfiles.findIndex(p => p.id === id);
      if (idx >= 0) {
        pendingProfiles[idx].status = "REJECTED";
        return pendingProfiles[idx];
      }
      return null;
    },
    findUser: (emailOrId, password) => {
      return allUsers.find(u =>
        (u.email.toLowerCase() === emailOrId.toLowerCase() || u.id.toLowerCase() === emailOrId.toLowerCase()) &&
        u.password === password
      );
    },
    getUserById: (id) => allUsers.find(u => u.id === id),
    getBranch: (id) => branches.find(b => b.id === id)
  };
})();
