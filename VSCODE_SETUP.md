# ProjectPulse: VS Code setup on Windows

This guide runs the existing Spring Boot API, React dashboard, and Java desktop agent. The backend uses the in-memory H2 database by default; MySQL and the Hyperledger Fabric network are not required for local development.

## 1. Open the project

In VS Code, choose **File → Open Folder...** and open:

```text
C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse
```

Or from PowerShell:

```powershell
code "C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse"
```

Keep this folder as the workspace root. The Maven and npm task paths are relative to it.

## 2. Install the recommended extensions

When VS Code prompts you about workspace recommendations, select **Install**. The recommendations include the Java Extension Pack, Spring Boot support, Maven support, ESLint, and Prettier. Java 21 and Node.js/npm must be installed and on `PATH`.

Check the prerequisites in the integrated PowerShell terminal:

```powershell
java -version
node --version
npm.cmd --version
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -version
```

The project includes Maven 3.9.6, so a separate system Maven install is not necessary.

## 3. Install frontend dependencies

From the project root:

```powershell
Set-Location "C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse\frontend"
npm.cmd install
```

The checked-in `node_modules` is not required; `npm.cmd install` restores dependencies from `package-lock.json`.

## 4. Start the backend

From a project-root terminal:

```powershell
Set-Location "C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse"
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -f .\backend\pom.xml spring-boot:run
```

This uses Java 21, Spring Boot 3.3.4, and the development H2 database. No MySQL service is needed. The API listens at `http://localhost:8080`; Swagger UI is at `http://localhost:8080/swagger-ui.html`.

In a second terminal, check the health endpoint:

```powershell
Invoke-RestMethod http://localhost:8080/api/health
```

Backend tests and packaging:

```powershell
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -f .\backend\pom.xml test
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -f .\backend\pom.xml package
```

## 5. Start the frontend

Open another integrated terminal:

```powershell
Set-Location "C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse\frontend"
npm.cmd run dev
```

Open `http://localhost:5173`. Vite proxies `/api` requests to `http://localhost:8080`, and the frontend uses relative `/api` URLs. The backend must be running for login and dashboard data.

Build the production frontend bundle with:

```powershell
npm.cmd run build
```

## 6. Launch the desktop agent

Build the executable JAR if needed:

```powershell
Set-Location "C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse"
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -f .\desktop-agent\pom.xml package
```

Launch the GUI:

```powershell
java -jar .\desktop-agent\target\projectpulse-desktop-agent-1.0.0.jar
```

In the agent window, sign in with a ProjectPulse account, choose a project, click **Browse...** to select the project folder you consent to monitor, then click **Start Tracking**. The GUI connects to `http://localhost:8080` by default. It records file-event metadata only, not file contents.

The CLI mode prompts for the ProjectPulse email and password without placing either on the command line. It registers the device, lets you choose from projects in your active organization, watches the selected directory, and uploads event batches:

```powershell
java -jar .\desktop-agent\target\projectpulse-desktop-agent-1.0.0.jar --headless --server=http://localhost:8080 --dir="C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse"
```

Optionally specify a project ID available to the signed-in user:

```powershell
java -jar .\desktop-agent\target\projectpulse-desktop-agent-1.0.0.jar --headless --server=http://localhost:8080 --project-id=1 --dir="C:\path\to\your\project"
```

Run this command in an integrated terminal so the CLI can prompt for credentials. Do not put passwords or JWT tokens in `.vscode` files or command arguments. Agent tests:

```powershell
.\scripts\tools\apache-maven-3.9.6\bin\mvn.cmd -f .\desktop-agent\pom.xml test
```

## 7. Use the dashboard

Open [http://localhost:5173](http://localhost:5173), then sign in or register an account. The backend development bootstrap admin is configured by the `ADMIN_INITIAL_EMAIL` and `ADMIN_INITIAL_PASSWORD` environment variables (defaults are in `backend\src\main\resources\application.yml`). The UI requires a backend account; if you change the bootstrap credentials, set the same values before starting the backend.

## 8. Run from VS Code tasks and stop services

Choose **Terminal → Run Task...** and select any of:

- **ProjectPulse: Start Backend**
- **ProjectPulse: Start Frontend**
- **ProjectPulse: Start Desktop Agent** (GUI)
- **ProjectPulse: Start Desktop Agent (CLI)** (terminal sign-in)
- **ProjectPulse: Run Backend Tests**
- **ProjectPulse: Run Agent Tests**
- **ProjectPulse: Build Frontend**
- **ProjectPulse: Build All**
- **ProjectPulse: Start All Services**

Long-running service tasks use dedicated integrated terminals so output and startup errors remain visible. For debugging, open **Run and Debug** and choose **ProjectPulse: Backend + Frontend**, **ProjectPulse: Backend (Debug)**, or one of the desktop-agent launch configurations.

To stop an individual service, focus its integrated terminal and press **Ctrl+C**. Close the desktop agent window to stop GUI tracking. `Start All Services` runs backend, frontend, and GUI agent in separate task terminals; stop each task terminal with **Ctrl+C** and close the agent window.

## 9. Troubleshooting

- **`java` is not recognized or Java is not 21:** Install a JDK 21 distribution and add its `bin` directory to `PATH`; restart VS Code and recheck `java -version`.
- **Maven command not found:** Use the project Maven command shown above; the system-wide `mvn` command is optional.
- **Port 8080 or 5173 is occupied:** Stop the other process using that port, then rerun the corresponding task. The backend port can also be changed with `PORT`, but the Vite proxy and agent server URL must then be updated to match.
- **Frontend cannot log in or shows API errors:** Confirm `http://localhost:8080/api/health` responds, then restart Vite. Its `/api` proxy points to port 8080 in `frontend\vite.config.js`.
- **No projects appear in the agent:** Sign in with an account that belongs to an organization with at least one project; newly registered and development-seeded accounts receive a workspace.
- **The agent cannot connect:** Confirm the backend is running and the URL is `http://localhost:8080`. Use the GUI to enter the URL and log in, or pass `--server=...` in CLI mode.
- **Maven tests fail with dependency/network errors:** Retry after network connectivity returns; Maven resolves dependencies from the local cache or configured repositories.
- **Fabric-related features are unavailable:** Blockchain anchoring is optional and disabled by default; Docker Desktop and the Fabric network are needed only to exercise the live ledger integration.
