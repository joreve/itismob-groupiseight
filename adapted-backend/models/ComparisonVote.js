const mongoose = require('mongoose');

const comparisonVoteSchema = new mongoose.Schema(
  {
    userEmail: { type: String, required: true, lowercase: true, index: true },
    pairKey: { type: String, required: true, index: true },
    verdict: { type: String, enum: ['SOURCE', 'TARGET', 'EQUAL'], required: true }
  },
  { timestamps: true }
);

comparisonVoteSchema.index({ userEmail: 1, pairKey: 1 }, { unique: true });

module.exports = mongoose.model('ComparisonVote', comparisonVoteSchema);