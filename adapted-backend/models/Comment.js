const mongoose = require('mongoose');

const commentSchema = new mongoose.Schema(
  {
    reviewId: { type: mongoose.Schema.Types.ObjectId, ref: 'Review', default: null },
    pairKey: { type: String, default: null, index: true }, // for ComparisonActivity discussions
    userEmail: { type: String, required: true, lowercase: true },
    authorName: { type: String, default: '' },
    commentText: { type: String, required: true },
    likes: [{ type: String }]
  },
  { timestamps: true }
);

module.exports = mongoose.model('Comment', commentSchema);