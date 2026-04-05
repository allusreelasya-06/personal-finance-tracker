document.addEventListener('DOMContentLoaded', () => {

    // ================= NAVIGATION =================
    const navButtons = document.querySelectorAll('.nav-btn');
    const views = document.querySelectorAll('.view');
    const pageTitle = document.getElementById('page-title');

    navButtons.forEach(btn => {
        btn.addEventListener('click', () => {
            const target = btn.getAttribute('data-target');

            navButtons.forEach(b => b.classList.remove('active'));
            btn.classList.add('active');

            views.forEach(v => v.classList.remove('active'));
            document.getElementById(target).classList.add('active');

            pageTitle.textContent = btn.textContent;

            fetchData();

            if (target === 'budget') {
                fetchBudget();
            }
        });
    });

    // ================= ADD TRANSACTION =================
    const form = document.getElementById('transaction-form');

    form.addEventListener('submit', async (e) => {
        e.preventDefault();

        const data = {
            amount: document.getElementById('amount').value,
            type: document.getElementById('type').value,
            category: document.getElementById('category').value,
            date: document.getElementById('date').value
        };

        await fetch('http://localhost:7070/api/transactions', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(data)
        });

        alert("Transaction added ✅");
        form.reset();
        fetchData();
    });

    // ================= ADD BUDGET =================
    const budgetForm = document.getElementById('budget-form');

    budgetForm.addEventListener('submit', async (e) => {
        e.preventDefault();

        const payload = JSON.stringify({
            category: document.getElementById('bcategory').value.trim(),
            amount: document.getElementById('bamount').value.trim(),
            month: document.getElementById('month').value.trim()
        });

        console.log("Sending budget:", payload);

        const res = await fetch('http://localhost:7070/api/budget', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: payload
        });

        const msg = await res.text();
        console.log("Response:", msg);

        if (res.ok) {
            alert("Budget saved ✅");
            budgetForm.reset();
            fetchBudget();
        } else {
            alert("Error saving budget: " + msg);
        }
    });

    let lineChart, pieChart;

    // ================= FETCH TRANSACTIONS =================
    async function fetchData() {
        const res = await fetch('http://localhost:7070/api/transactions');
        const data = await res.json();

        updateDashboard(data);

        const activeView = document.querySelector('.view.active').id;

        if (activeView === 'dashboard') renderCharts(data);
        if (activeView === 'history') updateTransactionTable(data);
        if (activeView === 'reports') updateCategoryTable(data);

        checkBudgetWarning(data);
    }

    // ================= FETCH BUDGET =================
    async function fetchBudget() {
        const res = await fetch('http://localhost:7070/api/budget');
        const data = await res.json();

        console.log("Budget data:", data);

        const table = document.getElementById('budget-table-body');
        table.innerHTML = '';

        if (data.length === 0) {
            table.innerHTML = '<tr><td colspan="5" style="text-align:center;">No budgets set yet.</td></tr>';
            return;
        }

        data.forEach(item => {
            const row = document.createElement('tr');
            row.innerHTML = `
                <td>${item.category}</td>
                <td id="amt-${item.id}">${item.amount}</td>
                <td>${item.month}</td>
                <td>
                    <button class="submit-btn" style="padding:5px 12px;font-size:13px;"
                        onclick="editBudget(${item.id}, ${item.amount})">Update</button>
                </td>
                <td>
                    <button class="delete-btn"
                        onclick="deleteBudget(${item.id})">Delete</button>
                </td>
            `;
            table.appendChild(row);
        });
    }

    // ================= BUDGET WARNING =================
    async function checkBudgetWarning(transactions) {

        const res = await fetch('http://localhost:7070/api/budget');
        const budgets = await res.json();

        const expenseMap = {};

        transactions.forEach(item => {
            if (item.type !== "Expense") return;
            const cat = item.category;
            const amt = parseFloat(item.amount || 0);
            expenseMap[cat] = (expenseMap[cat] || 0) + amt;
        });

        budgets.forEach(b => {
            const spent = expenseMap[b.category] || 0;
            const limit = parseFloat(b.amount);
            if (spent > limit) {
                alert(`⚠️ Budget exceeded for ${b.category}!\nSpent: ${spent} / Budget: ${limit}`);
            }
        });
    }

    // ================= DASHBOARD =================
    function updateDashboard(data) {
        let income = 0;
        let expense = 0;

        data.forEach(item => {
            const amt = parseFloat(item.amount || 0);
            if (item.type === "Income") income += amt;
            else expense += amt;
        });

        const balance = income - expense;

        document.getElementById('income').textContent = income;
        document.getElementById('expense').textContent = expense;
        document.getElementById('balance').textContent = balance;
    }

    // ================= CHARTS =================
    function renderCharts(data) {

        let dateMap = {};

        data.forEach(item => {
            if (item.type !== "Expense") return;
            const date = item.date;
            const amt = parseFloat(item.amount || 0);
            dateMap[date] = (dateMap[date] || 0) + amt;
        });

        const labels = Object.keys(dateMap).sort();
        const values = labels.map(d => dateMap[d]);

        if (lineChart) lineChart.destroy();

        lineChart = new Chart(document.getElementById('lineChart'), {
    type: 'line',
    data: {
        labels,
        datasets: [{
            label: "Daily Expenses",
            data: values
        }]
    },
    options: {
        responsive: true,
        maintainAspectRatio: false   // ⭐ MUST
    }
});
        let categoryMap = {};

        data.forEach(item => {
            if (item.type !== "Expense") return;
            const cat = item.category;
            const amt = parseFloat(item.amount || 0);
            categoryMap[cat] = (categoryMap[cat] || 0) + amt;
        });

        const pieLabels = Object.keys(categoryMap);
        const pieValues = pieLabels.map(c => categoryMap[c]);

        if (pieChart) pieChart.destroy();

        pieChart = new Chart(document.getElementById('pieChart'), {
            type: 'pie',
            data: {
                labels: pieLabels,
                datasets: [{
                    data: pieValues,
                    backgroundColor: [
                        '#6c63ff','#f7b731','#fc5c65',
                        '#26de81','#45aaf2','#fd9644'
                    ]
                }]
            }
        });
    }

    // ================= TRANSACTION TABLE =================
    function updateTransactionTable(data) {
        const table = document.getElementById('history-table-body');
        table.innerHTML = '';

        data.forEach(item => {
            const row = document.createElement('tr');
            row.innerHTML = `
                <td>${item.trans_id}</td>
                <td>${item.type}</td>
                <td>${item.category}</td>
                <td>${item.amount}</td>
                <td>${item.date}</td>
                <td>
                    <button class="delete-btn" onclick="deleteTransaction(${item.trans_id})">Delete</button>
                </td>
            `;
            table.appendChild(row);
        });
    }

    // ================= CATEGORY REPORT =================
    function updateCategoryTable(data) {
        const table = document.getElementById('category-table-body');
        table.innerHTML = '';

        const map = {};

        data.forEach(item => {
            if (item.type !== "Expense") return;
            const cat = item.category;
            const amt = parseFloat(item.amount || 0);
            map[cat] = (map[cat] || 0) + amt;
        });

        for (let cat in map) {
            const row = document.createElement('tr');
            row.innerHTML = `
                <td>${cat}</td>
                <td>${map[cat]}</td>
            `;
            table.appendChild(row);
        }
    }

    // ================= DELETE TRANSACTION =================
    window.deleteTransaction = async function (id) {
        if (!confirm("Delete this transaction?")) return;

        await fetch(`http://localhost:7070/api/transactions/${id}`, {
            method: 'DELETE'
        });

        alert("Deleted ✅");
        fetchData();
    }

    // ================= DELETE BUDGET =================
    window.deleteBudget = async function (id) {
        if (!confirm("Delete this budget?")) return;

        console.log("DELETE url:", `http://localhost:7070/api/budget/${id}`);

        try {
            const res = await fetch(`http://localhost:7070/api/budget/${id}`, {
                method: 'DELETE'
            });

            console.log("DELETE status:", res.status);
            const msg = await res.text();
            console.log("DELETE response:", msg);

            if (res.ok) {
                alert("Budget deleted ✅");
                fetchBudget();
            } else {
                alert("Delete failed: " + msg);
            }
        } catch (err) {
            console.error("DELETE error:", err);
            alert("Network error: " + err.message);
        }
    }

    // ================= UPDATE BUDGET =================
    window.editBudget = async function (id, currentAmount) {
        const newAmount = prompt("Enter new budget amount:", currentAmount);

        if (newAmount === null || newAmount.trim() === '') return;
        if (isNaN(newAmount)) {
            alert("Please enter a valid number");
            return;
        }

        console.log("PUT url:", `http://localhost:7070/api/budget/${id}`);
        console.log("PUT body:", JSON.stringify({ amount: newAmount.trim() }));

        try {
            const res = await fetch(`http://localhost:7070/api/budget/${id}`, {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ amount: newAmount.trim() })
            });

            console.log("PUT status:", res.status);
            const msg = await res.text();
            console.log("PUT response:", msg);

            if (res.ok) {
                alert("Budget updated ✅");
                fetchBudget();
            } else {
                alert("Update failed: " + msg);
            }
        } catch (err) {
            console.error("PUT error:", err);
            alert("Network error: " + err.message);
        }
    }

    // ================= INITIAL LOAD =================
    fetchData();
});