const mongoose = require('mongoose');

const libraryItemSchema = new mongoose.Schema(
  {
    userEmail: { type: String, required: true, lowercase: true, index: true },
    mediaKey: { type: String, required: true }, // e.g., "MOVIE:603" or "SAMPLE:1"
    title: { type: String, required: true },
    creator: { type: String, default: '' },
    category: { type: String, default: '' }, // Book, Movie, TV Show, Music
    year: { type: String, default: '' },
    coverUrl: { type: String, default: '' },
    coverResId: { type: Number, default: 0 },
    status: {
      type: String,
      enum: ['Currently Consuming', 'Completed', 'Plan to Consume', 'Dropped'],
      default: 'Plan to Consume'
    },
    isFavorite: { type: Boolean, default: false }
  },
  { timestamps: true }
);

libraryItemSchema.index({ userEmail: 1, mediaKey: 1 }, { unique: true });

module.exports = mongoose.model('LibraryItem', libraryItemSchema);