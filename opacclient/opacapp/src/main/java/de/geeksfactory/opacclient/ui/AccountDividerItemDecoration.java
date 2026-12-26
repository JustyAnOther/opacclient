package de.geeksfactory.opacclient.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.RecyclerView;
import de.geeksfactory.opacclient.R;
import de.geeksfactory.opacclient.frontend.adapter.AccountAdapter;

/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
public class AccountDividerItemDecoration extends RecyclerView.ItemDecoration {
    private final Drawable mDividerWithInset;
    private final Drawable mDividerWithoutInset;

    public AccountDividerItemDecoration(Context context) {
        mDividerWithInset = ContextCompat.getDrawable(context, R.drawable.list_divider_inset);
        mDividerWithoutInset = ContextCompat.getDrawable(context, R.drawable.list_divider);
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        final int left = parent.getPaddingLeft();
        final int right = parent.getWidth() - parent.getPaddingRight();

        final int childCount = parent.getChildCount();
        for (int i = 0; i < childCount; i++) {
            final View child = parent.getChildAt(i);
            final RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);

            if (!isDecorated(child, parent)) continue;
            if (!(vh instanceof AccountAdapter.ViewHolder)) continue;

            final RecyclerView.LayoutParams params = (RecyclerView.LayoutParams) child
                    .getLayoutParams();
            final int top = child.getBottom() + params.bottomMargin;

            final Drawable drawable = (
                    ((AccountAdapter.ViewHolder) vh).isCoversHidden()
                            ? mDividerWithoutInset
                            : mDividerWithInset
            );
            final int bottom = top + drawable.getIntrinsicHeight();
            drawable.setBounds(left, top, right, bottom);
            drawable.draw(c);
        }
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
            @NonNull RecyclerView.State state) {
        if (isDecorated(view, parent)) {
            outRect.set(0, 0, 0, mDividerWithInset.getIntrinsicHeight());
        }
    }

    private boolean isDecorated(View view, RecyclerView parent) {
        RecyclerView.ViewHolder vh = parent.getChildViewHolder(view);

        if (parent.getAdapter() instanceof ConcatAdapter) {
            if (vh instanceof AccountAdapter.ViewHolder) {
                int bindingPos = vh.getBindingAdapterPosition();
                RecyclerView.Adapter<?> adapter = vh.getBindingAdapter();
                return (adapter instanceof AccountAdapter
                        && bindingPos != RecyclerView.NO_POSITION
                        && bindingPos < adapter.getItemCount() - 1);
            }
            return true;
        } else {
            int pos = parent.getChildAdapterPosition(view);
            if (pos != RecyclerView.NO_POSITION) {
                View nextView = parent.getChildAt(pos + 1);
                if (nextView != null) {
                    RecyclerView.ViewHolder vh2 = parent.getChildViewHolder(nextView);
                    return vh instanceof AccountAdapter.ViewHolder &&
                            vh2 instanceof AccountAdapter.ViewHolder;
                }
            }
        }
        return false;
    }
}
