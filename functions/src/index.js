const functions = require('firebase-functions');
const admin = require('firebase-admin');
const nodemailer = require('nodemailer');
const { google } = require('googleapis');

admin.initializeApp();

// Get config values
const config = functions.config();
const gmailConfig = config.gmail;

// Create OAuth2 client
const oauth2Client = new google.auth.OAuth2(
    gmailConfig.client_id,
    gmailConfig.client_secret,
    'https://developers.google.com/oauthplayground'
);

oauth2Client.setCredentials({
    refresh_token: gmailConfig.refresh_token
});

// Create transporter
const transporter = nodemailer.createTransport({
    service: 'gmail',
    auth: {
        type: 'OAuth2',
        user: gmailConfig.email,
        clientId: gmailConfig.client_id,
        clientSecret: gmailConfig.client_secret,
        refreshToken: gmailConfig.refresh_token,
        accessToken: gmailConfig.access_token
    }
});

exports.sendBudgetReport = functions.firestore
    .document('users/{userId}/budgetData/{month}')
    .onWrite(async (change, context) => {
        const userId = context.params.userId;
        const month = context.params.month;
        
        // Get user's email
        const userDoc = await admin.firestore().collection('users').doc(userId).get();
        const userEmail = userDoc.data()?.email;
        
        if (!userEmail) {
            console.error('No email found for user:', userId);
            return null;
        }

        // Get the budget data
        const budgetData = change.after.data();
        if (!budgetData) {
            console.error('No budget data found for:', month);
            return null;
        }

        // Format the email content
        const emailContent = formatEmailContent(budgetData, month);

        // Send email
        try {
            await transporter.sendMail({
                from: gmailConfig.email,
                to: userEmail,
                subject: `Budget Report - ${month}`,
                html: emailContent
            });
            
            console.log('Email sent successfully to:', userEmail);
        } catch (error) {
            console.error('Error sending email:', error);
            throw new functions.https.HttpsError('internal', 'Failed to send email');
        }
    });

function formatEmailContent(budgetData, month) {
    const expenseCategories = budgetData.ExpenseCategories || [];
    const totalIncome = budgetData.Income || 0;
    const totalExpense = budgetData.Expense || 0;
    const totalSavings = budgetData.Savings || 0;

    let html = `
        <!DOCTYPE html>
        <html>
        <head>
            <style>
                body { font-family: Arial, sans-serif; }
                .report { max-width: 600px; margin: 0 auto; }
                .header { background-color: #f8f9fa; padding: 20px; text-align: center; }
                .content { padding: 20px; }
                .summary { margin-bottom: 30px; }
                .category { margin-bottom: 15px; }
                .anomaly { color: #dc3545; }
                .normal { color: #28a745; }
            </style>
        </head>
        <body>
            <div class="report">
                <div class="header">
                    <h1>Budget Report - ${month}</h1>
                </div>
                <div class="content">
                    <div class="summary">
                        <h2>Summary</h2>
                        <p>Total Income: ₹${totalIncome.toFixed(2)}</p>
                        <p>Total Expenses: ₹${totalExpense.toFixed(2)}</p>
                        <p>Total Savings: ₹${totalSavings.toFixed(2)}</p>
                    </div>
                    <div class="categories">
                        <h2>Category Analysis</h2>
    `;

    expenseCategories.forEach(category => {
        const categoryName = category.category;
        const amount = category.amount;
        const isAnomaly = category.isAnomaly;
        const percentageChange = category.percentageChange;

        html += `
            <div class="category">
                <h3>${categoryName}</h3>
                <p>Amount: ₹${amount.toFixed(2)}</p>
                <p class="${isAnomaly ? 'anomaly' : 'normal'}">
                    ${isAnomaly 
                        ? `⚠️ Anomaly detected: ${percentageChange.toFixed(1)}% change from average`
                        : '✅ No unusual spending detected'}
                </p>
            </div>
        `;
    });

    html += `
                    </div>
                </div>
            </div>
        </body>
        </html>
    `;

    return html;
} 