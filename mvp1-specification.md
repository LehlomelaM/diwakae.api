# MVP 1 Specification: The Event Board Foundation

## Objective

To build a functional event board where venues can create accounts to post events, and regular users (or artists) can view a feed of those events.

## 1. Core Features (Scope)

* **Authentication:** Users can register and log in as either a `VENUE` or a `USER`.
* **Venue Actions:** Create an event (Title, description, date, city) and manage its images: upload and remove up to 3 venue-owned images per event (for MVP, "replace" means delete the old image and upload a new one). Images are resized/re-encoded server-side into 480/960/1600 px JPEG variants.
* **User Actions:** View a public feed of all upcoming events.

---

## 2. Database Schema (PostgreSQL)

You will need four main tables for this MVP: `users`, `cities`, `events`, and `event_images`.

**Table: `users`**

* `id` (Primary Key, UUID or Auto-increment Integer)
* `email` (String, Unique)
* `password_hash` (String, encrypted via BCrypt)
* `role` (String: either 'VENUE' or 'USER')
* `name` (String; required for `VENUE`, optional for `USER`)
* `created_at` (Timestamp)

**Table: `cities`**

* `id` (Primary Key)
* `name` (String, Unique)

The following cities are loaded on startup: `Cape Town`, `Johannesburg`, `Durban`, `Pretoria`.

**Table: `events`**

* `id` (Primary Key)
* `venue_id` (Foreign Key pointing to `users.id`)
* `title` (String)
* `description` (Text)
* `event_date` (Timestamp in UTC)
* `city_id` (Foreign Key pointing to `cities.id`)

**Table: `event_images`**

* `id` (Primary Key)
* `event_id` (Foreign Key pointing to `events.id`, `ON DELETE CASCADE`)
* `object_key` (String; extension-less base key of the stored image variants)
* `position` (Smallint 1..3; unique per event)
* `width`, `height` (Integer; dimensions of the uploaded source image after EXIF orientation is applied)
* `created_at` (Timestamp)

Each event has at most 3 images, owned by the venue that owns the event. The server downscales the
upload into up to three progressive JPEG variants (480, 960 and 1600 px wide, never upscaled),
applies EXIF orientation, strips metadata and stores them on local disk. `EventResponse.images`
exposes the images, their positions/dimensions and the relative variant URLs.

---

## 3. Backend Plan (Java / Spring Boot)

Your backend acts as the bridge between the database and the frontend.

### File Structure

```text
src/main/java/com/eventapp/
 ├── EventAppApplication.java      # Main starting point
 ├── config/                       # Security and CORS configurations
 │    └── SecurityConfig.java
 ├── controllers/                  # The API endpoints the frontend calls
 │    ├── AuthController.java
 │    └── EventController.java
 ├── models/                       # Database blueprints
 │    ├── User.java
 │    └── Event.java
 ├── repositories/                 # Database interaction interfaces
 │    ├── UserRepository.java
 │    └── EventRepository.java
 └── services/                     # Business logic
      ├── AuthService.java
      └── EventService.java
```

### API Endpoints Needed

    POST /api/auth/register (Creates a new user/venue)
    POST /api/auth/login (Verifies password, returns a JWT token)
    POST /api/events (Protected route: Only logged-in VENUE can create an event)
    POST /api/events/{eventId}/images (Protected route: owning VENUE uploads an event image)
    DELETE /api/events/{eventId}/images/{imageId} (Protected route: owning VENUE removes an event image)
    GET /api/events (Public route: Returns a list of all events)
    GET /api/cities (Public route: Returns a list of cities)

## 4. Frontend Plan (React)

You will use React to build a simple, clean user interface.
File Structure

src/
 ├── App.jsx                 # Handles routing (moving between pages)
 ├── pages/
 │    ├── Home.jsx           # Shows the event feed
 │    ├── Login.jsx          # Login form
 │    ├── Register.jsx       # Registration form
 │    └── CreateEvent.jsx    # Form for venues to post events
 ├── components/
 │    ├── Navbar.jsx         # Top navigation bar
 │    └── EventCard.jsx      # UI component for a single event
 └── services/
      └── api.js             # JavaScript functions that use `fetch()` to call your Spring Boot backend

## 5. Logic & Algorithms (Pagination)

When your app grows, you cannot send every single event to the frontend at once. You must use pagination.

If you have N total events in your database and you want to display k events per page, the total number of pages P is calculated as:

P=⌈N/k​⌉

(Note: ⌈...⌉ represents the ceiling function, meaning you always round up. If N=55 and k=10, then P=6 pages).

Your frontend will pass the current page number to the Spring Boot backend like this: /api/events?page=1&size=10.



### NOT MVP1 

1. verify email after registration
