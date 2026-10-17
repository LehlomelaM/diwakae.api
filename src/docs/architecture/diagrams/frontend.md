# Frontend route, component and data flow

The frontend lives in the sibling repository `diwakae.ui` (React 19 + Vite). It uses the React
Router **data router** (`createBrowserRouter` + `RouterProvider`), TanStack Query for server
state, and a small token context.

```mermaid
flowchart TB
    main["main.jsx<br/>RouterProvider"] --> router["router.jsx<br/>createBrowserRouter"]
    router --> app["App.jsx root layout<br/>QueryProvider + AuthProvider + Navbar + Outlet + BackToTop + ScrollRestoration"]

    app --> home["/ Home.jsx<br/>hero, filter chips, feed, pager"]
    app --> login["/login Login.jsx"]
    app --> register["/register Register.jsx"]
    app --> detail["/events/:id EventDetail.jsx<br/>stub"]
    app --> guard{"RequireAuth<br/>isAuthenticated?"}
    guard -->|"yes"| create["/events/new CreateEvent.jsx<br/>stub"]
    guard -->|"no"| login

    subgraph data["Data layer"]
        authp["AuthProvider.jsx<br/>token in localStorage"]
        queryp["QueryProvider.jsx<br/>QueryClient, staleTime 30s, retry 1"]
        api["services/api.js<br/>sole fetch() caller"]
    end

    subgraph hooks["Hooks"]
        useevents["useEvents"]
        usefilters["useEventFilters"]
        usecities["useCities"]
    end

    home --> useevents
    home --> usefilters
    useevents --> api
    usefilters --> api
    usecities --> api
    login --> authp
    register --> authp
    create --> authp
    create --> api
    authp --> api
    useevents -.->|"useQuery"| queryp
    usefilters -.->|"useQuery"| queryp

    api -->|"GET /api/events"| backend["Spring Boot API :8080"]
    api -->|"GET /api/events/filters"| backend
    api -->|"POST /api/auth/*"| backend
    api -->|"POST /api/events + Bearer token"| backend
```

## Route map

| Route | Element | Guard | State |
|---|---|---|---|
| `/` | `Home.jsx` | none | Fully implemented: filter chips, pagination, featured rail |
| `/login` | `Login.jsx` | redirects to `/` if already authenticated | Implemented |
| `/register` | `Register.jsx` | redirects to `/` if already authenticated | Implemented |
| `/events/:id` | `EventDetail.jsx` | none | **Stub** — "Event details coming soon" (`diwakae.ui/src/pages/EventDetail.jsx`) |
| `/events/new` | `CreateEvent.jsx` | `RequireAuth` -> `/login` | **Stub** — "Create event coming soon" (`diwakae.ui/src/pages/CreateEvent.jsx`) |

Route errors are caught by `ErrorBoundary` via the root route's `errorElement`
(`diwakae.ui/src/router.jsx:18`).

## Data and state

- `src/services/api.js` is the only module that calls `fetch`. A non-2xx response throws an
  `Error` carrying the backend `message`, `.status` and parsed `.body`
  (`diwakae.ui/src/services/api.js:24-40`).
- `AuthProvider` keeps the JWT in `localStorage` under `token` and exposes
  `{ token, isAuthenticated, login, register, logout }`
  (`diwakae.ui/src/context/AuthProvider.jsx:6-31`).
- `useEvents` keys the query by `['events', page, size, cityFilter, genreFilter]` and keeps the
  previous page visible during refetches via `keepPreviousData`
  (`diwakae.ui/src/hooks/useEvents.js:26-35`).
- The URL is the source of truth for feed filters: `?city`, `?genre` and `?page`
  (`diwakae.ui/src/pages/Home.jsx:43-47`). Text search is display-only and not sent to the API
  (`Home.jsx:49,86,197-211`).

## API calls made by the SPA

| Helper | Backend call | Auth |
|---|---|---|
| `getEvents` | `GET /api/events?page&size&cityId&genreId` | Public |
| `getEventFilters` | `GET /api/events/filters` | Public |
| `getCities` | `GET /api/cities` | Public |
| `register` | `POST /api/auth/register` | Public |
| `login` | `POST /api/auth/login` | Public |
| `createEvent` | `POST /api/events` | `Authorization: Bearer <token>` |

Matching backend contract: `src/docs/API.md:15-21`.
