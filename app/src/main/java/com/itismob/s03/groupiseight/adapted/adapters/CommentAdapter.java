package com.itismob.s03.groupiseight.adapted.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.models.CommentModel;

import java.util.ArrayList;
import java.util.List;

public class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.CommentViewHolder> {

    public interface OnCommentActionListener {
        void onEditComment(CommentModel comment, int position);
    }

    public interface OnCommentLikeListener {
        void onLikeToggled(CommentModel comment, int position);
    }

    private final List<CommentModel> comments = new ArrayList<>();
    private String currentEmail;
    private OnCommentActionListener actionListener;
    private OnCommentLikeListener likeListener;

    public CommentAdapter(List<CommentModel> comments) {
        this(comments, null, null);
    }

    public CommentAdapter(List<CommentModel> comments, String currentEmail, OnCommentActionListener actionListener) {
        if (comments != null) {
            this.comments.addAll(comments);
        }
        this.currentEmail = currentEmail != null ? currentEmail.trim().toLowerCase() : "";
        this.actionListener = actionListener;
    }

    public void setCurrentEmail(String currentEmail) {
        this.currentEmail = currentEmail != null ? currentEmail.trim().toLowerCase() : "";
    }

    public void setActionListener(OnCommentActionListener actionListener) {
        this.actionListener = actionListener;
    }

    public void setOnCommentLikeListener(OnCommentLikeListener listener) {
        this.likeListener = listener;
    }

    public void updateComments(List<CommentModel> newComments) {
        this.comments.clear();
        if (newComments != null) {
            this.comments.addAll(newComments);
        }
        notifyDataSetChanged();
    }

    public void addComment(CommentModel comment) {
        if (comment != null) {
            this.comments.add(0, comment);
            notifyItemInserted(0);
        }
    }

    @NonNull
    @Override
    public CommentViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_comment, parent, false);
        return new CommentViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CommentViewHolder holder, int position) {
        holder.bind(comments.get(position), position, currentEmail, actionListener, likeListener);
    }

    @Override
    public int getItemCount() {
        return comments.size();
    }

    static class CommentViewHolder extends RecyclerView.ViewHolder {
        private final ImageView avatarImg;
        private final TextView authorText;
        private final TextView timeText;
        private final TextView commentText;
        private final MaterialButton likeBtn;
        private final View editBtn;

        CommentViewHolder(@NonNull View itemView) {
            super(itemView);
            avatarImg = itemView.findViewById(R.id.img_comment_avatar);
            authorText = itemView.findViewById(R.id.tv_comment_author);
            timeText = itemView.findViewById(R.id.tv_comment_time);
            commentText = itemView.findViewById(R.id.tv_comment_text);
            likeBtn = itemView.findViewById(R.id.btn_comment_like);
            editBtn = itemView.findViewById(R.id.btn_comment_edit);
        }

        void bind(CommentModel comment, int position, String activeUserEmail, OnCommentActionListener actionListener, OnCommentLikeListener likeListener) {
            if (authorText != null) authorText.setText(comment.getAuthorName());
            if (timeText != null) timeText.setText(comment.getTimestamp());
            if (commentText != null) commentText.setText(comment.getCommentText());

            if (likeBtn != null) {
                likeBtn.setText(comment.getLikesCount() > 0 ? String.valueOf(comment.getLikesCount()) : "");
                likeBtn.setOnClickListener(v -> {
                    comment.toggleLike();
                    likeBtn.setText(comment.getLikesCount() > 0 ? String.valueOf(comment.getLikesCount()) : "");
                    if (likeListener != null) {
                        likeListener.onLikeToggled(comment, position);
                    }
                });
            }

            String commentUser = comment.getUserEmail() != null ? comment.getUserEmail().trim().toLowerCase() : "";
            String commentAuthor = comment.getAuthorName() != null ? comment.getAuthorName().trim().toLowerCase() : "";
            String normActiveEmail = activeUserEmail != null ? activeUserEmail.trim().toLowerCase() : "";

            boolean isOwner = !normActiveEmail.isEmpty() && (normActiveEmail.equals(commentUser) || normActiveEmail.equals(commentAuthor));

            if (editBtn != null) {
                if (isOwner) {
                    editBtn.setVisibility(View.VISIBLE);
                    editBtn.setOnClickListener(v -> triggerEdit(actionListener, comment));
                } else {
                    editBtn.setVisibility(View.GONE);
                }
            }

            if (isOwner) {
                itemView.setOnLongClickListener(v -> {
                    triggerEdit(actionListener, comment);
                    return true;
                });
            } else {
                itemView.setOnLongClickListener(null);
            }

            if (avatarImg != null && comment.getAvatarResId() != 0) {
                avatarImg.setImageResource(comment.getAvatarResId());
            }
        }

        private void triggerEdit(OnCommentActionListener actionListener, CommentModel comment) {
            if (actionListener != null) {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    actionListener.onEditComment(comment, pos);
                }
            }
        }
    }
}
