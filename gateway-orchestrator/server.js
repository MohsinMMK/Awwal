import express from 'express';
import cors from 'cors';

const app = express();
const PORT = process.env.PORT || 3000;

app.use(cors());
app.use(express.json());

// Log requests
app.use((req, res, next) => {
  console.log(`[${new Date().toISOString()}] ${req.method} ${req.url}`);
  next();
});

// A database to store mock chat history/status
const db = {
  bookingConfirmed: false,
  calendarEventAdded: false,
};

// Standard helper to write SSE events
const sendSSE = (res, type, data) => {
  const frame = {
    type,
    timestamp: new Date().toISOString(),
    payload: data,
  };
  res.write(`data: ${JSON.stringify(frame)}\n\n`);
};

// Stream endpoint mimicking Hermes agent completing a multi-step task with Generative UI
app.get('/api/chat/stream', (req, res) => {
  const prompt = req.query.prompt || 'book a flight';
  
  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    'Connection': 'keep-alive',
    'Access-Control-Allow-Origin': '*',
  });

  console.log(`Starting stream for prompt: "${prompt}"`);

  let step = 0;
  
  const interval = setInterval(() => {
    switch (step) {
      case 0:
        sendSSE(res, 'TEXT_FRAME', {
          text: "Understood. I will help you coordinate your upcoming trip. First, let me check your Google Workspace calendar for any conflicts between June 5th and June 10th."
        });
        break;

      case 1:
        sendSSE(res, 'THOUGHT_FRAME', {
          state: "RUNNING",
          activity: "Querying Google Calendar API...",
          thought: "Checking calendar slots between June 5 and June 10. Need to find at least a 3-day block that is free of conflicts.",
          connector: "google_workspace"
        });
        break;

      case 2:
        sendSSE(res, 'THOUGHT_FRAME', {
          state: "SUCCESS",
          activity: "Analyzed calendar schedule.",
          thought: "Found a perfect open window! You are completely free from June 6th (Thursday) to June 8th (Saturday). No events scheduled.",
          connector: "google_workspace"
        });
        break;

      case 3:
        sendSSE(res, 'TEXT_FRAME', {
          text: "Awesome, you are completely free from June 6th to June 8th. I am now searching for flight deals from New York (JFK) to Los Angeles (LAX) for those exact dates."
        });
        break;

      case 4:
        sendSSE(res, 'THOUGHT_FRAME', {
          state: "RUNNING",
          activity: "Searching flights (JFK -> LAX)...",
          thought: "Scanning airline databases. Comparing Delta, JetBlue, and American Airlines for optimal departure times.",
          connector: "meta_business"
        });
        break;

      case 5:
        // Stream the dynamic Generative UI comparison card!
        sendSSE(res, 'UI_FRAME', {
          cardId: "flight_selection_101",
          schema: {
            type: "card",
            title: "Available Flight Options",
            style: {
              border: "thin",
              padding: "medium",
              theme: "slate"
            },
            children: [
              {
                type: "text",
                text: "Select a departure flight matching your free window (June 6 - June 8):",
                style: "body"
              },
              {
                type: "flight_option",
                id: "flight_delta_101",
                airline: "Delta Air Lines",
                price: "$340",
                duration: "6h 15m",
                departure: "08:30 AM (JFK)",
                arrival: "11:45 AM (LAX)",
                class: "Economy Classic"
              },
              {
                type: "flight_option",
                id: "flight_jetblue_202",
                airline: "JetBlue Airways",
                price: "$390",
                duration: "6h 05m",
                departure: "11:15 AM (JFK)",
                arrival: "02:20 PM (LAX)",
                class: "Blue Mint Extra"
              },
              {
                type: "row",
                children: [
                  {
                    type: "button",
                    label: "Choose Delta (Recommended)",
                    action: "book_flight",
                    payload: { flightId: "flight_delta_101", airline: "Delta", price: "$340" }
                  },
                  {
                    type: "button",
                    label: "Choose JetBlue",
                    action: "book_flight",
                    payload: { flightId: "flight_jetblue_202", airline: "JetBlue", price: "$390" }
                  }
                ]
              }
            ]
          }
        });
        break;

      case 6:
        sendSSE(res, 'TEXT_FRAME', {
          text: "I've loaded the top options. Please select which flight you prefer, and I'll proceed with booking it and blocking out your Google Calendar."
        });
        clearInterval(interval);
        res.end();
        console.log("Initial stream completed. Awaiting client interaction.");
        break;
    }
    step++;
  }, 2000);

  req.on('close', () => {
    clearInterval(interval);
    console.log("Client closed connection.");
  });
});

// Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
app.post('/api/chat/action', (req, res) => {
  const { action, payload } = req.body;
  console.log(`Received user action: "${action}" with payload:`, payload);

  if (action === 'book_flight') {
    db.bookingConfirmed = true;
    db.calendarEventAdded = true;

    // Simulate booking process and return updated Server-Driven UI!
    return res.status(200).json({
      success: true,
      text: `Booking initiated for ${payload.airline} (${payload.flightId}) at ${payload.price}.`,
      updatedUi: {
        cardId: "booking_confirmation_101",
        schema: {
          type: "card",
          title: "Booking Confirmed",
          style: {
            border: "thick",
            padding: "medium",
            theme: "monochrome"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: "Ticket Reserved Successfully",
              subtitle: `Delta Flight DL-101 | JFK -> LAX`
            },
            {
              type: "text",
              text: `I have blocked out June 6th to June 8th on your Google Calendar and sent the receipt to your Gmail.`,
              style: "body"
            },
            {
              type: "integration_badge",
              integrations: [
                { name: "Google Calendar", status: "EVENT_CREATED" },
                { name: "Gmail", status: "RECEIPT_SENT" }
              ]
            },
            {
              type: "button",
              label: "View Calendar Event",
              action: "open_calendar",
              payload: { eventId: "cal_evt_jfk_lax_668" }
            }
          ]
        }
      }
    });
  }

  res.status(400).json({ error: "Unknown action" });
});

// Start server
app.listen(PORT, () => {
  console.log(`====================================================`);
  console.log(`Gateway Orchestrator running on: http://localhost:${PORT}`);
  console.log(`SSE Stream Endpoint: http://localhost:${PORT}/api/chat/stream`);
  console.log(`Action Endpoint: http://localhost:${PORT}/api/chat/action`);
  console.log(`====================================================`);
});
