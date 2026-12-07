# Kad Universiti — Free Online Multiplayer (Java Backend)

This edition is configured for a **Render Free web service**. It does not request a paid persistent disk or a paid database.

## Important data warning

The game saves player and trade data in text files under `/tmp/kad-universiti-data` while the server is running. Render Free services use an ephemeral filesystem: data can be erased when the service restarts, is redeployed, or is moved to another instance. This edition is suitable for a short, temporary event where losing game data is acceptable. It does **not** guarantee that player progress will survive a restart.

## Deploy using Render

1. Upload the **contents** of this project folder to the top level of your GitHub repository. Do not upload the ZIP file itself.
2. Confirm that `Dockerfile` and `render.yaml` are visible at the repository's top level.
3. In Render, choose **New + → Blueprint** (not Web Service) and connect the GitHub repository.
4. Render reads `render.yaml` and should show a service named `kad-universiti` with the **Free** plan.
5. When prompted for `KAD_ROOM_PASSWORD`, enter a room password and save it.
6. Review the plan. The configuration has no `disk:` section and should not request a persistent disk.
7. Create/deploy the Blueprint. Wait for the deployment to finish.
8. Open the public `onrender.com` URL. When prompted by the browser, use username `kad` and the room password you set.
9. Share the URL and room password with your friends. They can connect from different Wi-Fi networks.

## Local setup

Requirements: JDK 17 or later.

- Windows: double-click `run.bat`, then open `http://localhost:8080`.
- macOS/Linux: run `chmod +x run.sh && ./run.sh`, then open `http://localhost:8080`.

## Project structure

- `Dockerfile` — compiles and starts the Java server.
- `render.yaml` — free Render web-service configuration; no persistent disk.
- `backend/` — Java server, game logic, models, custom exceptions and university data.
- `frontend/` — browser GUI that calls the Java API.

## Multiplayer and security notes

- Everyone using the same public URL shares the same server, player list and trade board.
- The player list and trading board refresh automatically.
- The room password is a shared access gate, not individual account authentication. Anyone who knows it may be able to use another player's username. Only share it with people you trust.
- Do not use real personal information as player names.
- Render's free service may sleep when idle and can take a little time to wake up. Availability and free-plan limits are controlled by Render and may change.


## Trading and AI university assistant update

- The trading form now automatically excludes the card selected under **Give** from the **Want** list, preventing invalid same-card offers. Offers can be accepted by another player who owns the requested card, or cancelled by the player who posted them.
- Open a university card in your collection to use **Ask about this university**. The server only answers questions about cards the current player owns. The assistant receives the university facts stored in `universities.txt` and is instructed not to invent current admissions, fee, programme or accreditation details.
- The AI feature uses the Google Gemini Developer API from the Java backend. It is configured to use `gemini-3.8-flash` by default. Google offers a free tier for selected models, subject to model availability and rate limits. On the free tier, Google may use submitted prompts and responses to improve its products; do not send private or sensitive information.

### Enable the free-tier Gemini AI feature on Render

1. Open Google AI Studio: https://aistudio.google.com/ and sign in.
2. Open the API keys page and create an API key for a project with Gemini API access.
3. In the Render dashboard, open the `kad-universiti` web service and go to **Environment**.
4. Add an environment variable named `GEMINI_API_KEY` and paste the key as its value. Do not put the key in `frontend/app.js`, commit it to GitHub, or share it in chat.
5. Optionally add `GEMINI_MODEL` with value `gemini-3.8-flash`. Otherwise the backend uses that default.
6. Save the environment changes and redeploy the service.

If `GEMINI_API_KEY` is not configured, trading and the rest of the game continue to work, but the AI chat displays a setup message. The free tier has usage limits; if HTTP 429 occurs, wait for the quota window to reset and check usage in Google AI Studio.
