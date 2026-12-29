const shows = db.getSiblingDB("flashticket").getCollection("event_shows");

shows.updateOne(
  { _id: UUID("a1b2c3d4-e5f6-7a8b-9c0d-1e2f3a4b5c6d") },
  {
    $setOnInsert: {
      title: "Coldplay: Music of the Spheres - Live in Mumbai",
      venue: "DY Patil Stadium, Navi Mumbai",
      showTime: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000),
      totalSeats: 100,
      availableSeats: 100,
      price: NumberDecimal("75.00"),
      createdAt: new Date(),
      updatedAt: new Date(),
    },
  },
  { upsert: true },
);

shows.updateOne(
  { _id: UUID("b2c3d4e5-f6a7-8b9c-0d1e-2f3a4b5c6d7e") },
  {
    $setOnInsert: {
      title: "Midnight Sessions: Electronic Flash Festival",
      venue: "Grand Arena, Mumbai",
      showTime: new Date(Date.now() + 14 * 24 * 60 * 60 * 1000),
      totalSeats: 250,
      availableSeats: 250,
      price: NumberDecimal("50.00"),
      createdAt: new Date(),
      updatedAt: new Date(),
    },
  },
  { upsert: true },
);
