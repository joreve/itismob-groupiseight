const mongoose = require('mongoose');

const userSchema = new mongoose.Schema(
  {
    email: { type: String, required: true, unique: true, lowercase: true, trim: true },
    passwordHash: { type: String, required: true },
    birthday: { type: String, default: '' },
    bio: { type: String, default: 'Avid reader, movie buff & music enthusiast' },
    memberSince: { type: String, default: () => String(new Date().getFullYear()) }
  },
  { timestamps: true }
);

module.exports = mongoose.model('User', userSchema);