const mongoose = require('mongoose');

const reviewSchema = new mongoose.Schema(
  {
    mediaKey: { type: String, required: true, index: true },
    userEmail: { type: String, required: true, lowercase: true, index: true },
    authorName: { type: String, default: '' },
    rating: { type: Number, required: true, min: 1, max: 5 },
    reviewText: { type: String, default: '' },
    hasSpoiler: { type: Boolean, default: false },
    likes: [{ type: String }] // array of user emails
  },
  { timestamps: true }
);

reviewSchema.index({ userEmail: 1, mediaKey: 1 }, { unique: true });

module.exports = mongoose.model('Review', reviewSchema);
