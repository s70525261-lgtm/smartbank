import BankIcon from "../components/BankIcon";
import BankArt from "../components/BankArt";
import DrawerClose from "../components/DrawerClose";
import ResponsiveDialog from "../components/ResponsiveDialog";
import CustomerTopbar from "../components/CustomerTopbar";
import { useEffect, useState } from "react";
import OfficerKyc from "./OfficerKyc";
import OfficerCases from "./OfficerCases";

const API_URL = import.meta.env.VITE_API_URL || "http://localhost:8081";

function OfficerDashboard({ token, onLogout, onEnterprise }) {

  const [activePage, setActivePage] = useState("dashboard");

  const [dashboard, setDashboard] = useState(null);
  const [customers, setCustomers] = useState([]);
  const [accounts, setAccounts] = useState([]);
  const [transactions, setTransactions] = useState([]);
  const [riskAlerts, setRiskAlerts] = useState([]);
  const [audit, setAudit] = useState(null);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [actionLoading, setActionLoading] = useState(null);

  const [customerSearch, setCustomerSearch] = useState("");
  const [transactionFilter, setTransactionFilter] = useState("");

  const authHeaders = {
    Authorization: `Bearer ${token}`,
    "Content-Type": "application/json",
  };

  // =========================================================
  // API HELPER
  // =========================================================

  const apiRequest = async (
    endpoint,
    options = {}
  ) => {

    const response = await fetch(
      `${API_URL}${endpoint}`,
      {
        ...options,
        headers: {
          ...authHeaders,
          ...(options.headers || {}),
        },
      }
    );

    if (
      response.status === 401 ||
      response.status === 403
    ) {
      onLogout();
      throw new Error("SESSION_EXPIRED");
    }

    const text = await response.text();

    let data = null;

    if (text) {
      try {
        data = JSON.parse(text);
      } catch {
        data = text;
      }
    }

    if (!response.ok) {
      throw new Error(
        data?.message ||
        data?.error ||
        "Request failed."
      );
    }

    return data;
  };

  const showAudit = async reference => {
    try {
      const entries = await apiRequest(`/api/transactions/reference/${encodeURIComponent(reference)}/audit`);
      setAudit({reference, entries});
    } catch (err) { setError(err.message); }
  };

  // =========================================================
  // INITIAL LOAD
  // =========================================================

  useEffect(() => {
    loadDashboard();
  }, []);

  const loadDashboard = async () => {

    try {

      setLoading(true);
      setError("");

      const data =
        await apiRequest(
          "/api/admin/dashboard"
        );

      setDashboard(data);

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(
          err.message ||
          "Unable to load dashboard."
        );
      }

    } finally {

      setLoading(false);
    }
  };
  // =========================================================
  // DEPOSIT FUNDS
  // =========================================================

  const depositFunds = async (accountId) => {

    const amountInput = window.prompt(
      "Enter deposit amount (INR):"
    );

    if (!amountInput) {
      return;
    }

    const amount = Number(amountInput);

    if (!amount || amount <= 0) {
      setError("Enter a valid deposit amount.");
      return;
    }

    try {

      setActionLoading(
        `deposit-${accountId}`
      );

      await apiRequest(
        `/api/admin/accounts/${accountId}/deposit`,
        {
          method: "POST",
          body: JSON.stringify({
            amount,
            description: "Officer deposit (testing)",
          }),
        }
      );

      const refreshedAccounts =
        await apiRequest("/api/admin/accounts");

      setAccounts(
        Array.isArray(refreshedAccounts)
          ? refreshedAccounts
          : []
      );

      await loadDashboard();

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setActionLoading(null);
    }
  };

  // =========================================================
  // CUSTOMERS
  // =========================================================

  const loadCustomers = async () => {

    try {

      setLoading(true);
      setError("");

      const data =
        await apiRequest(
          "/api/admin/customers"
        );

      setCustomers(
        Array.isArray(data) ? data : []
      );

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setLoading(false);
    }
  };

  // =========================================================
  // ACCOUNTS
  // =========================================================

  const loadAccounts = async () => {

    try {

      setLoading(true);
      setError("");

      const data =
        await apiRequest(
          "/api/admin/accounts"
        );

      setAccounts(
        Array.isArray(data) ? data : []
      );

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setLoading(false);
    }
  };

  // =========================================================
  // TRANSACTIONS
  // =========================================================

  const loadTransactions = async (
    status = ""
  ) => {

    try {

      setLoading(true);
      setError("");

      const endpoint =
        status
          ? `/api/admin/transactions?status=${status}`
          : "/api/admin/transactions";

      const data =
        await apiRequest(endpoint);

      setTransactions(
        Array.isArray(data) ? data : []
      );

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setLoading(false);
    }
  };

  // =========================================================
  // RISK ALERTS
  // =========================================================

  const loadRiskAlerts = async () => {

    try {

      setLoading(true);
      setError("");

      const data =
        await apiRequest(
          "/api/admin/risk-alerts"
        );

      setRiskAlerts(
        Array.isArray(data) ? data : []
      );

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setLoading(false);
    }
  };

  // =========================================================
  // KYC
  // =========================================================

  // =========================================================
  // NAVIGATION
  // =========================================================

  const navigate = (page) => {

    setActivePage(page);
    window.scrollTo({ top: 0, behavior: "instant" });
    setError("");

    if (page === "dashboard") {
      loadDashboard();
    }

    if (page === "customers") {
      loadCustomers();
    }

    if (page === "accounts") {
      loadAccounts();
    }

    if (page === "transactions") {
      loadTransactions(
        transactionFilter
      );
    }

    if (page === "risk") {
      loadRiskAlerts();
    }

    if (page === "kyc") {
      setLoading(false);
    }
  };

  // =========================================================
  // CUSTOMER ACTION
  // =========================================================

  const customerAction = async (
    customerId,
    action
  ) => {

    try {

      setActionLoading(
        `customer-${customerId}`
      );

      const updated =
        await apiRequest(
          `/api/admin/customers/${customerId}/${action}`,
          {
            method: "PUT",
          }
        );

      setCustomers(previous =>
        previous.map(customer =>
          customer.id === customerId
            ? updated
            : customer
        )
      );

      await loadDashboard();

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setActionLoading(null);
    }
  };

  // =========================================================
  // ACCOUNT ACTION
  // =========================================================

  const accountAction = async (
    accountId,
    action
  ) => {

    try {

      setActionLoading(
        `account-${accountId}`
      );

      const updated =
        await apiRequest(
          `/api/admin/accounts/${accountId}/${action}`,
          {
            method: "PUT",
          }
        );

      setAccounts(previous =>
        previous.map(account =>
          account.id === accountId
            ? updated
            : account
        )
      );

      await loadDashboard();

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setActionLoading(null);
    }
  };

  // =========================================================
  // TRANSACTION ACTION
  // =========================================================

  const transactionAction = async (
    transactionId,
    action
  ) => {

    const reason=window.prompt(action==="approve"?"Support override reason (required):":"Rejection reason (required):");
    if(!reason?.trim()) return;
    try {

      setActionLoading(
        `transaction-${transactionId}`
      );

      const updated =
        await apiRequest(
          `/api/admin/transactions/${transactionId}/${action}`,
          {
            method: "PUT",
            body: JSON.stringify({reason:reason.trim()}),
          }
        );

      setTransactions(previous =>
        previous.map(transaction =>
          transaction.id === transactionId
            ? updated
            : transaction
        )
      );

      await loadDashboard();

    } catch (err) {

      if (
        err.message !== "SESSION_EXPIRED"
      ) {
        setError(err.message);
      }

    } finally {

      setActionLoading(null);
    }
  };

  // =========================================================
  // KYC ACTION
  // =========================================================

  // =========================================================
  // FILTER CUSTOMERS
  // =========================================================

  const filteredCustomers =
    customers.filter(customer => {

      const search =
        customerSearch
          .trim()
          .toLowerCase();

      if (!search) {
        return true;
      }

      return (
        String(customer.id)
          .toLowerCase()
          .includes(search) ||

        String(
          customer.customerNumber || ""
        )
          .toLowerCase()
          .includes(search) ||

        String(
          customer.fullName || ""
        )
          .toLowerCase()
          .includes(search) ||

        String(
          customer.email || ""
        )
          .toLowerCase()
          .includes(search) ||

        String(
          customer.phone || ""
        )
          .toLowerCase()
          .includes(search)
      );
    });

  // =========================================================
  // FORMAT
  // =========================================================

  const money = value =>
    `₹${Number(value || 0).toLocaleString(
      "en-IN",
      {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
      }
    )}`;

  const statusClass = status => {

    if (status === "COMPLETED" ||
        status === "ACTIVE" ||
        status === "VERIFIED") {
      return "completed";
    }

    if (status === "PENDING" ||
        status === "PROCESSING") {
      return "pending";
    }

    return "blocked";
  };

  // =========================================================
  // LOADING
  // =========================================================

  if (loading && !dashboard) {

    return (
      <main className="loading-screen">

        <div className="loading-logo">
          ₹
        </div>

        <div className="loading-spinner" />

        <h2>
          Loading SmartBank
        </h2>

        <p>
          Preparing officer dashboard...
        </p>

      </main>
    );
  }

  // =========================================================
  // DASHBOARD PAGE
  // =========================================================

  const DashboardHome = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>

          <span className="eyebrow">
            SMARTBANK OPERATIONS
          </span>

          <h1>
            Bank Officer Dashboard
          </h1>

          <p>
            Monitor customers, accounts,
            transactions, KYC and risk.
          </p>

        </div>

      <BankArt kind="savings"/>
        </div>

      {dashboard && (

        <section className="stats-grid">

          <article className="stat-card balance-card">
            <div className="stat-top">
              <span>Customers</span>
              <div className="stat-icon"><BankIcon name="users"/></div>
            </div>

            <strong>
              {dashboard.totalCustomers}
            </strong>

            <span>
              {dashboard.activeCustomers} active
            </span>
          </article>

          <article className="stat-card">
            <div className="stat-top">
              <span>Accounts</span>
              <div className="stat-icon"><BankIcon name="card"/></div>
            </div>

            <strong>
              {dashboard.totalAccounts}
            </strong>

            <span>
              {dashboard.activeAccounts} active
            </span>
          </article>

          <article className="stat-card">
            <div className="stat-top">
              <span>Transactions</span>
              <div className="stat-icon"><BankIcon name="rupee"/></div>
            </div>

            <strong>
              {dashboard.totalTransactions}
            </strong>

            <span>
              {dashboard.completedTransactions} completed
            </span>
          </article>

          <article className="stat-card">
            <div className="stat-top">
              <span>Risk Alerts</span>
              <div className="stat-icon"><BankIcon name="alert"/></div>
            </div>

            <strong>
              {dashboard.highRiskTransactions}
            </strong>

            <span>
              High-risk transactions
            </span>
          </article>

          <article className="stat-card">
            <div className="stat-top">
              <span>Pending</span>
              <div className="stat-icon"><BankIcon name="clock"/></div>
            </div>

            <strong>
              {dashboard.pendingTransactions}
            </strong>

            <span>
              Transactions awaiting review
            </span>
          </article>

          <article className="stat-card">
            <div className="stat-top">
              <span>KYC</span>
              <div className="stat-icon"><BankIcon name="check"/></div>
            </div>

            <strong>
              {dashboard.pendingKyc}
            </strong>

            <span>
              Pending verification
            </span>
          </article>

        </section>
      )}

      <section
        className="dashboard-grid"
        style={{ marginTop: "25px" }}
      >

        <article className="quick-actions-card">

          <div className="section-header">

            <div>
              <h2>
                Pending Operations
              </h2>

              <p>
                Items requiring officer attention.
              </p>
            </div>

          </div>

          <div className="information-grid">

            <div>
              <span>Pending Transactions</span>
              <strong>
                {dashboard?.pendingTransactions || 0}
              </strong>
            </div>

            <div>
              <span>High Risk</span>
              <strong>
                {dashboard?.highRiskTransactions || 0}
              </strong>
            </div>

            <div>
              <span>Pending KYC</span>
              <strong>
                {dashboard?.pendingKyc || 0}
              </strong>
            </div>

            <div>
              <span>Blocked Customers</span>
              <strong>
                {dashboard?.blockedCustomers || 0}
              </strong>
            </div>

          </div>

        </article>

        <article className="bank-card">

          <div className="bank-card-header">

            <div>
              <span>OPERATIONS</span>
              <h2>
                SmartBank Control
              </h2>
            </div>

            <div className="bank-card-chip">
              SB
            </div>

          </div>

          <div className="bank-card-footer">

            <div>
              <span>FROZEN ACCOUNTS</span>
              <strong>
                {dashboard?.frozenAccounts || 0}
              </strong>
            </div>

            <div>
              <span>FAILED</span>
              <strong>
                {dashboard?.failedTransactions || 0}
              </strong>
            </div>

          </div>

        </article>

      </section>
    </>
  );

  // =========================================================
  // CUSTOMERS PAGE
  // =========================================================

  const CustomersPage = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>
          <span className="eyebrow">
            CUSTOMER MANAGEMENT
          </span>

          <h1>
            Customers
          </h1>

          <p>
            View and manage SmartBank customers.
          </p>
        </div>

        <button
          className="back-dashboard-button"
          onClick={loadCustomers}
        >
          <BankIcon name="refresh"/> Refresh
        </button>

      <BankArt kind="identity"/>
        </div>

      <section className="transactions-card">

        <div className="section-header">

          <div>
            <h2 className="visual-section-title"><BankIcon name="users"/> <span>Customer Directory</span></h2>

            <p>
              {filteredCustomers.length} customers
            </p>
          </div>

          <input
            value={customerSearch}
            onChange={e =>
              setCustomerSearch(e.target.value)
            }
            placeholder="Search customer..."
            style={{
              padding: "12px",
              border: "1px solid #d8dee9",
              borderRadius: "8px",
              minWidth: 0,
              maxWidth: "100%",
            }}
          />

        </div>

        {filteredCustomers.length === 0 ? (

          <div className="empty-state">

            <BankArt kind="empty" className="empty-art"/>

            <h3>
              No customers found
            </h3>

            <p>
              Try another search.
            </p>
          </div>

        ) : (

          <div className="transaction-list">

            {filteredCustomers.map(customer => (

              <div
                className="transaction-row detail-row"
                key={customer.id}
                style={{
                  display: "grid",
                  gridTemplateColumns:
                    "1.5fr 1fr 1fr auto",
                  gap: "20px",
                  alignItems: "center",
                }}
              >

                <div className="transaction-main">

                  <div className="transaction-icon"><BankIcon name="users"/></div>

                  <div>
                    <strong>
                      {customer.fullName}
                    </strong>

                    <span>
                      {customer.customerNumber}
                    </span>

                    <span>
                      {customer.email}
                    </span>
                  </div>

                </div>

                <div className="transaction-reference">

                  <span>
                    PHONE
                  </span>

                  <strong>
                    {customer.phone}
                  </strong>

                </div>

                <div>

                  <span
                    className={`status-pill ${
                      statusClass(
                        customer.status
                      )
                    }`}
                  >
                    {customer.status}
                  </span>

                  <span
                    className={`status-pill ${
                      statusClass(
                        customer.kycStatus
                      )
                    }`}
                    style={{
                      marginLeft: "8px",
                    }}
                  >
                    KYC {customer.kycStatus}
                  </span>

                </div>

                <div
                  style={{
                    display: "flex",
                    gap: "8px",
                  }}
                >

                  {customer.status === "ACTIVE" ? (

                    <button
                      className="back-dashboard-button"
                      disabled={
                        actionLoading ===
                        `customer-${customer.id}`
                      }
                      onClick={() =>
                        customerAction(
                          customer.id,
                          "block"
                        )
                      }
                    >
                      Block
                    </button>

                  ) : customer.status === "BLOCKED" ? (

                    <button
                      className="back-dashboard-button"
                      disabled={
                        actionLoading ===
                        `customer-${customer.id}`
                      }
                      onClick={() =>
                        customerAction(
                          customer.id,
                          "activate"
                        )
                      }
                    >
                      Activate
                    </button>

                  ) : null}

                </div>

              </div>

            ))}

          </div>

        )}

      </section>
    </>
  );

  // =========================================================
  // ACCOUNTS PAGE
  // =========================================================

  const AccountsPage = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>
          <span className="eyebrow">
            ACCOUNT MANAGEMENT
          </span>

          <h1>
            Accounts
          </h1>

          <p>
            Monitor and manage customer accounts.
          </p>
        </div>

        <button
          className="back-dashboard-button"
          onClick={loadAccounts}
        >
          <BankIcon name="refresh"/> Refresh
        </button>

      <BankArt kind="savings"/>
        </div>

      <section className="transactions-card">

        <div className="transaction-list">

          {accounts.map(account => (

            <div
              className="transaction-row detail-row"
              key={account.id}
              style={{
                display: "grid",
                gridTemplateColumns:
                  "1.5fr 1fr 1fr auto",
                gap: "20px",
                alignItems: "center",
              }}
            >

              <div className="transaction-main">

                <div className="transaction-icon">
                  ₹
                </div>

                <div>

                  <strong>
                    {account.accountNumber}
                  </strong>

                  <span>
                    {account.customerName}
                  </span>

                  <span>
                    {account.customerNumber}
                  </span>

                </div>

              </div>

              <div className="transaction-reference">

                <span>
                  BALANCE
                </span>

                <strong>
                  {money(account.balance)}
                </strong>

              </div>

              <div>

                <span
                  className={`status-pill ${
                    statusClass(
                      account.status
                    )
                  }`}
                >
                  {account.status}
                </span>

              </div>

              <div>

                {account.status === "ACTIVE" && (

                  <button
                    className="back-dashboard-button"
                    disabled={
                      actionLoading ===
                      `account-${account.id}`
                    }
                    onClick={() =>
                      accountAction(
                        account.id,
                        "freeze"
                      )
                    }
                  >
                    Freeze
                  </button>

                )}

                {account.status === "FROZEN" && (

                  <button
                    className="back-dashboard-button"
                    disabled={
                      actionLoading ===
                      `account-${account.id}`
                    }
                    onClick={() =>
                      accountAction(
                        account.id,
                        "activate"
                      )
                    }
                  >
                    Activate
                  </button>

                )}
                {account.status === "ACTIVE" && (

                  <button
                    className="back-dashboard-button"
                    disabled={
                      actionLoading ===
                      `deposit-${account.id}`
                    }
                    onClick={() =>
                      depositFunds(account.id)
                    }
                  >
                    Deposit
                  </button>

                )}

              </div>

            </div>

          ))}

        </div>

      </section>
    </>
  );

  // =========================================================
  // TRANSACTIONS PAGE
  // =========================================================

  const TransactionsPage = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>
          <span className="eyebrow">
            TRANSACTION MONITORING
          </span>

          <h1>
            Transactions
          </h1>

          <p>
            Review and resolve banking transactions.
          </p>
        </div>

        <select
          value={transactionFilter}
          onChange={e => {
            setTransactionFilter(
              e.target.value
            );

            loadTransactions(
              e.target.value
            );
          }}
          style={{
            padding: "12px",
            borderRadius: "8px",
            border: "1px solid #d8dee9",
          }}
        >

          <option value="">
            All Transactions
          </option>

          <option value="PENDING">
            Pending
          </option>

          <option value="COMPLETED">
            Completed
          </option>

          <option value="BLOCKED">
            Blocked
          </option>

          <option value="FAILED">
            Failed
          </option>

        </select>

      <BankArt kind="activity"/>
        </div>

      <section className="transactions-card">

        <div className="transaction-list">

          {transactions.length === 0 ? (

            <div className="empty-state">

              <BankArt kind="empty" className="empty-art"/>

              <h3>
                No transactions
              </h3>
            </div>

          ) : (

            transactions.map(transaction => (

              <div
                className="transaction-row detail-row"
                key={transaction.id}
                style={{
                  display: "grid",
                  gridTemplateColumns:
                    "1.5fr 1fr 1fr auto",
                  gap: "20px",
                  alignItems: "center",
                }}
              >

                <div className="transaction-main">

                  <div className="transaction-icon">
                    ₹
                  </div>

                  <div>

                    <strong>
                      {transaction.transactionReference}
                    </strong>

                    <span>
                      {transaction.customerName ||
                        "Customer"}
                    </span>

                    <span>
                      {transaction.sourceAccountNumber}
                    </span>
                    {transaction.releaseAfter && <span>Hold ends {transaction.releaseAfter.replace("T"," ")} (server time)</span>}
                    <button type="button" className="back-dashboard-button" onClick={() => showAudit(transaction.transactionReference)}>Audit history</button>

                  </div>

                </div>

                <div className="transaction-reference">

                  <span>
                    AMOUNT
                  </span>

                  <strong>
                    {money(
                      transaction.amount
                    )}
                  </strong>

                </div>

                <div>

                  <span
                    className={`status-pill ${
                      statusClass(
                        transaction.status
                      )
                    }`}
                  >
                    {transaction.status}
                  </span>

                  {transaction.riskScore >= 70 && (

                    <span
                      className="status-pill blocked"
                      style={{
                        marginLeft: "8px",
                      }}
                    >
                      RISK {transaction.riskScore}
                    </span>

                  )}

                </div>

                <div
                  style={{
                    display: "flex",
                    gap: "8px",
                  }}
                >

                  {(transaction.status === "PENDING" ||
                    transaction.status === "BLOCKED") && (

                    <>
                      <button
                        className="back-dashboard-button"
                        disabled={
                          actionLoading ===
                          `transaction-${transaction.id}`
                        }
                        onClick={() =>
                          transactionAction(
                            transaction.id,
                            "approve"
                          )
                        }
                      >
                        Support override
                      </button>

                      <button
                        className="back-dashboard-button"
                        disabled={
                          actionLoading ===
                          `transaction-${transaction.id}`
                        }
                        onClick={() =>
                          transactionAction(
                            transaction.id,
                            "reject"
                          )
                        }
                      >
                        Reject
                      </button>
                    </>

                  )}

                </div>

              </div>

            ))

          )}

        </div>

      </section>
    </>
  );

  // =========================================================
  // RISK PAGE
  // =========================================================

  const RiskPage = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>
          <span className="eyebrow">
            SECURITY OPERATIONS
          </span>

          <h1>
            Risk Alerts
          </h1>

          <p>
            Monitor high-risk banking activity.
          </p>
        </div>

        <button
          className="back-dashboard-button"
          onClick={loadRiskAlerts}
        >
          <BankIcon name="refresh"/> Refresh
        </button>

      <BankArt kind="safety"/>
        </div>

      <section className="transactions-card">

        <div className="transaction-list">

          {riskAlerts.length === 0 ? (

            <div className="empty-state">

              <BankArt kind="empty" className="empty-art"/>

              <h3>
                No high-risk transactions
              </h3>

              <p>
                SmartBank has no current high-risk alerts.
              </p>
            </div>

          ) : (

            riskAlerts.map(transaction => (

              <div
                className="transaction-row detail-row"
                key={transaction.id}
                style={{
                  display: "grid",
                  gridTemplateColumns:
                    "1.5fr 1fr 1fr",
                  gap: "20px",
                  alignItems: "center",
                }}
              >

                <div className="transaction-main">

                  <div className="transaction-icon"><BankIcon name="alert"/></div>

                  <div>

                    <strong>
                      {transaction.transactionReference}
                    </strong>

                    <span>
                      {transaction.customerName}
                    </span>

                    <span>
                      {transaction.riskReason ||
                        "High-risk transaction"}
                    </span>

                  </div>

                </div>

                <div className="transaction-reference">

                  <span>
                    AMOUNT
                  </span>

                  <strong>
                    {money(transaction.amount)}
                  </strong>

                </div>

                <div>

                  <span className="status-pill blocked">
                    RISK {transaction.riskScore}
                  </span>

                  <span
                    className="status-pill blocked"
                    style={{
                      marginLeft: "8px",
                    }}
                  >
                    {transaction.status}
                  </span>

                </div>

              </div>

            ))

          )}

        </div>

      </section>
    </>
  );

  // =========================================================
  // KYC PAGE
  // =========================================================

  // =========================================================
  // SETTINGS
  // =========================================================

  const SettingsPage = () => (

    <>
      <div className="page-heading illustrated-heading">

        <div>
          <span className="eyebrow">
            OFFICER ACCOUNT
          </span>

          <h1>
            Settings
          </h1>

          <p>
            SmartBank officer security and session controls.
          </p>
        </div>

      <BankArt kind="safety"/>
        </div>

      <section className="information-card">

        <div className="section-header">

          <div>
            <h2>
              Officer Session
            </h2>

            <p>
              Your account is authenticated using JWT.
            </p>
          </div>

          <span className="verified-badge">
            ✓ SECURE
          </span>

        </div>

        <div className="information-grid">

          <div>
            <span>ROLE</span>
            <strong>BANK OFFICER</strong>
          </div>

          <div>
            <span>AUTHENTICATION</span>
            <strong>JWT</strong>
          </div>

          <div>
            <span>ACCESS</span>
            <strong>Officer Operations</strong>
          </div>

          <div>
            <span>SESSION</span>
            <strong>Active</strong>
          </div>

        </div>

      </section>

      <section
        className="information-card"
        style={{ marginTop: "24px" }}
      >

        <div className="section-header">

          <div>
            <h2>
              Logout
            </h2>

            <p>
              End your current officer session.
            </p>
          </div>

        </div>

        <button
          className="logout-button"
          onClick={onLogout}
          style={{
            maxWidth: "200px",
          }}
        >
          ↪ Logout
        </button>

      </section>
    </>
  );

  // =========================================================
  // RENDER
  // =========================================================

  return (

    <div className="banking-layout">

      {/* SIDEBAR */}

      <aside className="sidebar" id="banking-navigation" aria-label="Banking navigation">
        <DrawerClose />

        <div className="sidebar-brand">

          <div className="sidebar-logo">
            ₹
          </div>

          <div>
            <strong>SmartBank</strong>
            <span>Banking Operations</span>
          </div>

        </div>

        <div className="sidebar-section-title">
          OFFICER MENU
        </div>

        <nav className="sidebar-nav">
          <button className="nav-link" onClick={onEnterprise}><span><BankIcon name="settings"/></span> Enterprise workspace</button>

          <button
            className={`nav-link ${
              activePage === "dashboard"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("dashboard")
            }
          >
            <span><BankIcon name="home"/></span>
            Dashboard
          </button>

          <button
            className={`nav-link ${
              activePage === "customers"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("customers")
            }
          >
            <span><BankIcon name="users"/></span>
            Customers
          </button>

          <button
            className={`nav-link ${
              activePage === "accounts"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("accounts")
            }
          >
            <span><BankIcon name="card"/></span>
            Accounts
          </button>

          <button
            className={`nav-link ${
              activePage === "transactions"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("transactions")
            }
          >
            <span><BankIcon name="activity"/></span>
            Transactions
          </button>

          <button
            className={`nav-link ${
              activePage === "risk"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("risk")
            }
          >
            <span>!</span>
            Risk Alerts
          </button>

          <button
            className={`nav-link ${
              activePage === "cases"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("cases")
            }
          >
            <span><BankIcon name="flag"/></span>
            Fraud Cases
          </button>

          <button
            className={`nav-link ${
              activePage === "kyc"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("kyc")
            }
          >
            <span><BankIcon name="check"/></span>
            KYC Verification
          </button>

        </nav>

        <div className="sidebar-section-title">
          ACCOUNT
        </div>

        <nav className="sidebar-nav">

          <button
            className={`nav-link ${
              activePage === "settings"
                ? "active"
                : ""
            }`}
            onClick={() =>
              navigate("settings")
            }
          >
            <span><BankIcon name="settings"/></span>
            Settings
          </button>

        </nav>

        <div className="sidebar-bottom">

          <div className="support-card">

            <BankArt kind="assistant" className="support-art"/>

            <div>
              <strong>
                Need help?
              </strong>

              <span>
                Contact SmartBank support
              </span>
            </div>

          </div>

          <button
            className="logout-button"
            onClick={onLogout}
          >
            <span><BankIcon name="logout"/></span>
            Logout
          </button>

        </div>

      </aside>

      {/* MAIN */}

      <main className="main-area">
        {audit && <ResponsiveDialog label="Transfer audit log" onClose={() => setAudit(null)} className="audit-dialog">
          <div className="section-header"><h2>Audit: {audit.reference}</h2><button type="button" className="back-dashboard-button" onClick={() => setAudit(null)}>Close</button></div>
          {audit.entries.length === 0 ? <p>No audit entries for this transfer.</p> : audit.entries.map(entry => <article key={entry.id} style={{padding:"10px 0",borderBottom:"1px solid #8885"}}>
            <strong>{entry.action}</strong><p>{entry.actorName || entry.actorRole}{entry.actorId != null ? ` #${entry.actorId}` : ""} · {entry.occurredAt?.replace("T"," ")} · IP {entry.ip || "not captured"}</p>
            {entry.details && <p>{entry.details}</p>}
          </article>)}
        </ResponsiveDialog>}

        <CustomerTopbar token={token} onLogout={onLogout} name={"Bank Officer"} officer/>

        <div className="page-content">

          {error && (

            <div
              className="dashboard-error"
              style={{
                marginBottom: "20px",
              }}
            >
              <span>!</span>
              {error}
            </div>

          )}

          {activePage === "dashboard" &&
            <DashboardHome />}

          {activePage === "customers" &&
            <CustomersPage />}

          {activePage === "accounts" &&
            <AccountsPage />}

          {activePage === "transactions" &&
            <TransactionsPage />}

          {activePage === "risk" &&
            <RiskPage />}

          {activePage === "kyc" &&
            <OfficerKyc token={token} onLogout={onLogout} />}

          {activePage === "cases" &&
            <OfficerCases token={token} onLogout={onLogout} />}

          {activePage === "settings" &&
            <SettingsPage />}

        </div>

      </main>

    </div>
  );
}

export default OfficerDashboard;