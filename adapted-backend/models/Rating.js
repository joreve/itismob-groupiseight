const mongoose = require('mongoose');

const ratingSchema = new mongoose.Schema(
  {
    mediaKey: { type: String, required: true, index: true },
    userEmail: { type: String, required: true, lowercase: true, index: true },
    rating: { type: Number, required: true, min: 1, max: 5 }
  },
  { timestamps: true }
);

ratingSchema.index({ userEmail: 1, mediaKey: 1 }, { unique: true });

module.exports = mongoose.model('Rating', ratingSchema);
