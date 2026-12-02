const dns = require('dns');
dns.setServers(['8.8.8.8', '1.1.1.1']);

require('dotenv').config();
const express = require('express');
const mongoose = require('mongoose');
const cors = require('cors');

const User = require('./models/User');
const LibraryItem = require('./models/LibraryItem');
const Review = require('./models/Review');
const Comment = require('./models/Comment');
const ComparisonVote = require('./models/ComparisonVote');

const app = express();
app.use(cors());
app.use(express.json());

// Log every incoming request so we can see Android hitting the server
app.use((req, res, next) => {
  console.log(`[${new Date().toLocaleTimeString()}] ${req.method} ${req.url}`);
  next();
});

// Health check
app.get('/', (req, res) => {
  res.json({ status: 'ok', message: 'Adapted API is running' });
});

// Register user
app.post('/api/users/register', async (req, res) => {
  try {
    const { email, passwordHash, birthday } = req.body;
    const normalizedEmail = email.toLowerCase().trim();

    const existing = await User.findOne({ email: normalizedEmail });
    if (existing) {
      return res.status(409).json({ error: 'Email already registered' });
    }

    const user = await User.create({
      email: normalizedEmail,
      passwordHash,
      birthday: birthday || ''
    });

    res.status(201).json({
      email: user.email,
      bio: user.bio,
      memberSince: user.memberSince
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Login user
app.post('/api/users/login', async (req, res) => {
  try {
    const { email, passwordHash } = req.body;
    const user = await User.findOne({ email: email.toLowerCase().trim() });

    if (!user || user.passwordHash !== passwordHash) {
      return res.status(401).json({ error: 'Invalid email or password' });
    }

    res.json({
      email: user.email,
      bio: user.bio,
      memberSince: user.memberSince
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Get dynamic Profile data (bio, memberSince, live stats, and favorites)
app.get('/api/users/:email/profile', async (req, res) => {
  try {
    const email = req.params.email.toLowerCase().trim();

    // Auto-create a profile record if the user logged in via legacy local AuthManager
    let user = await User.findOne({ email });
    if (!user) {
      user = await User.create({ email, passwordHash: 'legacy-local-user' });
    }

    const [trackedCount, reviewsCount, comparisonsCount, favorites] = await Promise.all([
      LibraryItem.countDocuments({ userEmail: email }),
      Review.countDocuments({ userEmail: email }),
      ComparisonVote.countDocuments({ userEmail: email }),
      LibraryItem.find({ userEmail: email, isFavorite: true }).sort({ updatedAt: -1 })
    ]);

    res.json({
      email: user.email,
      bio: user.bio,
      memberSince: user.memberSince,
      stats: {
        tracked: trackedCount,
        reviews: reviewsCount,
        comparisons: comparisonsCount,
        favorites: favorites.length
      },
      favorites
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Update user bio (supports both PUT and PATCH)
const updateBioHandler = async (req, res) => {
  try {
    const email = req.params.email.toLowerCase().trim();
    const { bio } = req.body;

    const user = await User.findOneAndUpdate(
      { email },
      { bio: bio || '' },
      { new: true, upsert: true }
    );

    res.json({ email: user.email, bio: user.bio });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
};

app.put('/api/users/:email/bio', updateBioHandler);
app.patch('/api/users/:email/bio', updateBioHandler);

// Connect to MongoDB Atlas and start server
const PORT = process.env.PORT || 3000;
mongoose
  .connect(process.env.MONGODB_URI)
  .then(() => {
    console.log('Connected to MongoDB Atlas');
    app.listen(PORT, () => console.log(`Server running on http://localhost:${PORT}`));
  })
  .catch((err) => {
    console.error('MongoDB connection error:', err.message);
    process.exit(1);
  });