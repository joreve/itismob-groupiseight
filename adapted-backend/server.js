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
const Rating = require('./models/Rating');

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
      { returnDocument: 'after', upsert: true }
    );

    res.json({ email: user.email, bio: user.bio });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
};

app.put('/api/users/:email/bio', updateBioHandler);
app.patch('/api/users/:email/bio', updateBioHandler);

// --- Reviews Endpoints ---

// Get reviews for a media item
app.get('/api/reviews', async (req, res) => {
  try {
    const { mediaId } = req.query;
    if (!mediaId) {
      return res.status(400).json({ error: 'mediaId query parameter is required' });
    }
    const reviews = await Review.find({ mediaKey: String(mediaId) }).sort({ createdAt: -1 });
    res.json(reviews);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Post or update (upsert) a review
app.post('/api/reviews', async (req, res) => {
  try {
    const { mediaId, userEmail, authorName, rating, reviewText } = req.body;
    if (!mediaId || !userEmail) {
      return res.status(400).json({ error: 'mediaId and userEmail are required' });
    }

    const email = userEmail.toLowerCase().trim();
    const mediaKey = String(mediaId);

    const review = await Review.findOneAndUpdate(
      { mediaKey, userEmail: email },
      {
        authorName: authorName || email,
        rating: rating || 5,
        reviewText: reviewText || ''
      },
      { returnDocument: 'after', upsert: true }
    );

    res.status(201).json(review);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Like / Unlike a review
app.post('/api/reviews/:id/like', async (req, res) => {
  try {
    const { userEmail } = req.body;
    const reviewId = req.params.id;
    if (!userEmail) {
      return res.status(400).json({ error: 'userEmail is required' });
    }

    const review = await Review.findById(reviewId);
    if (!review) {
      return res.status(404).json({ error: 'Review not found' });
    }

    const email = userEmail.toLowerCase().trim();
    const index = review.likes.indexOf(email);
    if (index > -1) {
      review.likes.splice(index, 1);
    } else {
      review.likes.push(email);
    }

    await review.save();
    res.json(review);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Update a review
app.put('/api/reviews/:id', async (req, res) => {
  try {
    const { rating, reviewText, userEmail } = req.body;
    const reviewId = req.params.id;

    const review = await Review.findById(reviewId);
    if (!review) {
      return res.status(404).json({ error: 'Review not found' });
    }

    if (userEmail && review.userEmail !== userEmail.toLowerCase().trim()) {
      return res.status(403).json({ error: 'Unauthorized to edit this review' });
    }

    if (rating !== undefined) {
      review.rating = Number(rating);
    }
    if (reviewText !== undefined) {
      review.reviewText = reviewText;
    }

    await review.save();
    res.json(review);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Delete a review
app.delete('/api/reviews/:id', async (req, res) => {
  try {
    const { userEmail } = req.query;
    const reviewId = req.params.id;

    const review = await Review.findById(reviewId);
    if (!review) {
      return res.status(404).json({ error: 'Review not found' });
    }

    if (userEmail && review.userEmail !== userEmail.toLowerCase().trim()) {
      return res.status(403).json({ error: 'Unauthorized to delete this review' });
    }

    await Review.deleteOne({ _id: reviewId });
    res.json({ success: true, message: 'Review deleted' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- Comments Endpoints ---

// Get comments for a review or comparison pair
app.get('/api/comments', async (req, res) => {
  try {
    const { reviewId, pairKey } = req.query;
    if (!reviewId && !pairKey) {
      return res.status(400).json({ error: 'reviewId or pairKey is required' });
    }
    const query = {};
    if (reviewId) query.reviewId = reviewId;
    if (pairKey) query.pairKey = pairKey;
    const comments = await Comment.find(query).sort({ createdAt: 1 });
    res.json(comments);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Post a new comment
app.post('/api/comments', async (req, res) => {
  try {
    const { reviewId, pairKey, userEmail, authorName, commentText } = req.body;
    if (!userEmail || !commentText) {
      return res.status(400).json({ error: 'userEmail and commentText are required' });
    }

    const comment = await Comment.create({
      reviewId: reviewId || null,
      pairKey: pairKey || null,
      userEmail: userEmail.toLowerCase().trim(),
      authorName: authorName || userEmail,
      commentText
    });

    res.status(201).json(comment);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Like / Unlike a comment
app.post('/api/comments/:id/like', async (req, res) => {
  try {
    const { userEmail } = req.body;
    const commentId = req.params.id;
    if (!userEmail) {
      return res.status(400).json({ error: 'userEmail is required' });
    }

    const comment = await Comment.findById(commentId);
    if (!comment) {
      return res.status(404).json({ error: 'Comment not found' });
    }

    const email = userEmail.toLowerCase().trim();
    const index = comment.likes.indexOf(email);
    if (index > -1) {
      comment.likes.splice(index, 1);
    } else {
      comment.likes.push(email);
    }

    await comment.save();
    res.json(comment);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- Comparison Votes Endpoints ---

app.get('/api/comparisonvotes', async (req, res) => {
  try {
    const { pairKey, userEmail } = req.query;
    if (!pairKey) {
      return res.status(400).json({ error: 'pairKey is required' });
    }

    const votes = await ComparisonVote.find({ pairKey });
    let sourceVotes = 0;
    let targetVotes = 0;
    let equalVotes = 0;
    let userVote = null;

    votes.forEach(v => {
      if (v.verdict === 'SOURCE') sourceVotes++;
      else if (v.verdict === 'TARGET') targetVotes++;
      else if (v.verdict === 'EQUAL') equalVotes++;

      if (userEmail && v.userEmail === userEmail.toLowerCase().trim()) {
        userVote = v.verdict;
      }
    });

    res.json({
      pairKey,
      sourceVotes,
      targetVotes,
      equalVotes,
      totalVotes: votes.length,
      userVote
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/comparisonvotes', async (req, res) => {
  try {
    const { pairKey, userEmail, verdict } = req.body;
    if (!pairKey || !userEmail || !verdict) {
      return res.status(400).json({ error: 'pairKey, userEmail, and verdict are required' });
    }

    const email = userEmail.toLowerCase().trim();
    await ComparisonVote.findOneAndUpdate(
      { pairKey, userEmail: email },
      { verdict },
      { new: true, upsert: true }
    );

    const votes = await ComparisonVote.find({ pairKey });
    let sourceVotes = 0;
    let targetVotes = 0;
    let equalVotes = 0;
    votes.forEach(v => {
      if (v.verdict === 'SOURCE') sourceVotes++;
      else if (v.verdict === 'TARGET') targetVotes++;
      else if (v.verdict === 'EQUAL') equalVotes++;
    });

    res.json({
      success: true,
      pairKey,
      sourceVotes,
      targetVotes,
      equalVotes,
      totalVotes: votes.length,
      userVote: verdict
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Update a comment
app.put('/api/comments/:id', async (req, res) => {
  try {
    const { commentText, userEmail } = req.body;
    const commentId = req.params.id;
    if (!commentText) {
      return res.status(400).json({ error: 'commentText is required' });
    }

    if (!mongoose.Types.ObjectId.isValid(commentId)) {
      return res.status(404).json({ error: 'Comment not found' });
    }

    const comment = await Comment.findById(commentId);
    if (!comment) {
      return res.status(404).json({ error: 'Comment not found' });
    }

    if (userEmail && comment.userEmail !== userEmail.toLowerCase().trim()) {
      return res.status(403).json({ error: 'Unauthorized to edit this comment' });
    }

    comment.commentText = commentText;
    await comment.save();
    res.json(comment);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Delete a comment
app.delete('/api/comments/:id', async (req, res) => {
  try {
    const { userEmail } = req.query;
    const commentId = req.params.id;

    if (!mongoose.Types.ObjectId.isValid(commentId)) {
      return res.status(404).json({ error: 'Comment not found' });
    }

    const comment = await Comment.findById(commentId);
    if (!comment) {
      return res.status(404).json({ error: 'Comment not found' });
    }

    if (userEmail && comment.userEmail !== userEmail.toLowerCase().trim()) {
      return res.status(403).json({ error: 'Unauthorized to delete this comment' });
    }

    await Comment.deleteOne({ _id: commentId });
    res.json({ success: true, message: 'Comment deleted' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- Ratings Endpoints ---

// Get average rating and count for a media item
app.get('/api/ratings', async (req, res) => {
  try {
    const { mediaKey: qKey, mediaId: qId, baseRating } = req.query;
    const mediaKey = qKey || (qId ? String(qId) : null);
    if (!mediaKey) {
      return res.status(400).json({ error: 'mediaKey or mediaId query parameter is required' });
    }
    const ratings = await Rating.find({ mediaKey });

    const base = (baseRating !== undefined && baseRating !== null && parseFloat(baseRating) > 0) ? parseFloat(baseRating) : 0.0;

    if (ratings.length === 0) {
      return res.json({
        mediaKey,
        averageRating: 0.0,
        count: 0,
        ratings: []
      });
    }

    let sum = 0;
    ratings.forEach(r => {
      sum += r.rating;
    });
    const count = ratings.length;
    const averageRating = Math.round((sum / count) * 10) / 10;

    res.json({
      mediaKey,
      averageRating,
      count,
      ratings
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Post or update a rating
app.post('/api/ratings', async (req, res) => {
  try {
    const { mediaKey: bKey, mediaId: bId, userEmail, rating, baseRating } = req.body;
    const mediaKey = bKey || (bId ? String(bId) : null);
    if (!mediaKey || !userEmail || rating === undefined) {
      return res.status(400).json({ error: 'mediaKey/mediaId, userEmail, and rating are required' });
    }

    const email = userEmail.toLowerCase().trim();

    await Rating.findOneAndUpdate(
      { mediaKey, userEmail: email },
      { rating: Number(rating) },
      { returnDocument: 'after', upsert: true }
    );

    const ratings = await Rating.find({ mediaKey });
    let sum = 0;
    ratings.forEach(r => {
      sum += r.rating;
    });
    const count = ratings.length;
    const averageRating = count > 0 ? Math.round((sum / count) * 10) / 10 : 0.0;

    res.status(201).json({
      success: true,
      mediaKey,
      averageRating,
      count
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- Library Endpoints ---

// Get library items for a user (or a single item if mediaKey is provided)
app.get('/api/library', async (req, res) => {
  try {
    const { userEmail, status, category, mediaKey } = req.query;
    if (!userEmail) {
      return res.status(400).json({ error: 'userEmail query parameter is required' });
    }

    const email = userEmail.toLowerCase().trim();
    const query = { userEmail: email };

    if (mediaKey) {
      query.mediaKey = mediaKey;
      const item = await LibraryItem.findOne(query);
      return res.json(item || null);
    }

    if (status && status !== 'All') {
      query.status = status;
    }
    if (category && category !== 'All') {
      query.category = category;
    }

    const items = await LibraryItem.find(query).sort({ updatedAt: -1 });
    res.json(items);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Add or update (upsert) a library item
app.post('/api/library', async (req, res) => {
  try {
    const {
      userEmail,
      mediaKey,
      title,
      creator,
      category,
      year,
      coverUrl,
      coverResId,
      status,
      isFavorite
    } = req.body;

    if (!userEmail || !mediaKey || !title) {
      return res.status(400).json({ error: 'userEmail, mediaKey, and title are required' });
    }

    const email = userEmail.toLowerCase().trim();
    const updateData = {
      title,
      creator: creator || '',
      category: category || '',
      year: year || '',
      coverUrl: coverUrl || '',
      coverResId: coverResId || 0
    };

    if (status !== undefined) {
      updateData.status = status;
    }
    if (isFavorite !== undefined) {
      updateData.isFavorite = Boolean(isFavorite);
    }

    const item = await LibraryItem.findOneAndUpdate(
      { userEmail: email, mediaKey },
      updateData,
      { returnDocument: 'after', upsert: true }
    );

    res.status(200).json(item);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Delete a library item
app.delete('/api/library', async (req, res) => {
  try {
    const { userEmail, mediaKey } = req.query;
    if (!userEmail || !mediaKey) {
      return res.status(400).json({ error: 'userEmail and mediaKey query parameters are required' });
    }

    const email = userEmail.toLowerCase().trim();
    await LibraryItem.deleteOne({ userEmail: email, mediaKey });
    res.json({ success: true, message: 'Item removed from library' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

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