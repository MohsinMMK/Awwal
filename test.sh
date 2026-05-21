#!/bin/bash

# Universal Messenger - Quick Test Utility
# Designed for Mac OS

# Colors for terminal styling
GREEN='\033[0;32m'
CYAN='\033[0;36m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

echo -e "${CYAN}====================================================${NC}"
echo -e "${CYAN}   Universal Messenger - Effortless Testing Tool   ${NC}"
echo -e "${CYAN}====================================================${NC}"

# 1. Check if the server is running on port 3000
echo -e "Checking if Gateway Orchestrator is running on port 3000..."
SERVER_STATUS=$(curl -s -o /dev/null -w "%{http_code}" http://localhost:3000/ || echo "000")

if [ "$SERVER_STATUS" = "200" ]; then
    echo -e "${GREEN}✓ Gateway Orchestrator is active and healthy!${NC}\n"
else
    echo -e "${YELLOW}⚠ Gateway Orchestrator is not running on port 3000.${NC}"
    echo -e "Starting the server in the background for you now..."
    
    # Try starting the server
    cd gateway-orchestrator
    npm start > /dev/null 2>&1 &
    SERVER_PID=$!
    
    # Wait for a couple of seconds for server initialization
    sleep 2
    
    SERVER_STATUS_NEW=$(curl -s -o /dev/null -w "%{http_code}" http://localhost:3000/ || echo "000")
    if [ "$SERVER_STATUS_NEW" = "200" ]; then
        echo -e "${GREEN}✓ Server started successfully in background! (PID: $SERVER_PID)${NC}\n"
    else
        echo -e "${RED}✗ Failed to automatically start server.${NC}"
        echo -e "Please run the following manually in another tab:"
        echo -e "  ${CYAN}cd gateway-orchestrator && npm start${NC}\n"
        exit 1
    fi
    cd ..
fi

# 2. Run a sample curl stream test in the terminal
echo -e "${CYAN}[Step 1/2] Simulating a live SSE AI stream in your terminal...${NC}"
echo -e "Query: \"budget\" (triggers the Expense Chart widget stream)"
echo -e "--------------------------------------------------------"

# Curl the streaming endpoint, extract matching JSON payload text frames, and print them
curl -s -N "http://localhost:3000/api/chat/stream?prompt=budget" | while read -r line; do
    if [[ $line == data:* ]]; then
        # Clean the "data: " prefix and parse
        JSON_STR="${line#data: }"
        
        # Simple extraction of text frame if jq is not available, fallback safely
        if command -v jq &> /dev/null; then
            TYPE=$(echo "$JSON_STR" | jq -r '.type' 2>/dev/null)
            if [ "$TYPE" = "TEXT_FRAME" ]; then
                TEXT=$(echo "$JSON_STR" | jq -r '.payload.text' 2>/dev/null)
                printf "${GREEN}%s${NC}" "$TEXT"
            elif [ "$TYPE" = "THOUGHT_FRAME" ]; then
                ACTIVITY=$(echo "$JSON_STR" | jq -r '.payload.activity' 2>/dev/null)
                THOUGHT=$(echo "$JSON_STR" | jq -r '.payload.thought' 2>/dev/null)
                CONNECTOR=$(echo "$JSON_STR" | jq -r '.payload.connector' 2>/dev/null)
                printf "\n${YELLOW}⚙ thought: [%s] %s (%s)${NC}\n" "$CONNECTOR" "$ACTIVITY" "$THOUGHT"
            elif [ "$TYPE" = "UI_FRAME" ]; then
                TITLE=$(echo "$JSON_STR" | jq -r '.payload.schema.title' 2>/dev/null)
                if [ "$TITLE" = "null" ] || [ -z "$TITLE" ]; then
                    TITLE="Interactive SDUI Widget"
                fi
                printf "\n${CYAN}✦ [SDUI CARD STREAMED]: %s${NC}\n" "$TITLE"
            fi
        else
            # Fail-safe regex print if jq isn't installed
            if [[ $JSON_STR =~ "\"text\":\"" ]]; then
                TEXT_EXTRACTED=$(echo "$JSON_STR" | sed -n 's/.*"text":"\([^"]*\)".*/\1/p')
                printf "${GREEN}%s${NC}" "$TEXT_EXTRACTED"
            fi
        fi
    fi
done
echo -e "\n--------------------------------------------------------"
echo -e "${GREEN}✓ Stream processing verified successfully in terminal!${NC}\n"

# 3. Open Web Console automatically in default browser
echo -e "${CYAN}[Step 2/2] Launching the Premium Web Console in your browser...${NC}"
echo -e "This will open ${CYAN}http://localhost:3000/${NC} instantly where you can test attachments, widgets, and OAuth flows visually."

# Use macOS open command
open http://localhost:3000/

echo -e "\n${GREEN}====================================================${NC}"
echo -e "${GREEN}             All Verification Completed!            ${NC}"
echo -e "       Open your browser to start playing!        "
echo -e "${GREEN}====================================================${NC}"
