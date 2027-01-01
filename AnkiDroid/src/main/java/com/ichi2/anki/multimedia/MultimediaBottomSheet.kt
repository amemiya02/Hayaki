// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.multimedia

import android.app.Dialog
import android.os.Bundle
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.OPEN_CAMERA
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.OPEN_DRAWING
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.SELECT_AUDIO_FILE
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.SELECT_AUDIO_RECORDING
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.SELECT_IMAGE_FILE
import com.ichi2.anki.multimedia.MultimediaBottomSheet.MultimediaAction.SELECT_VIDEO_FILE
import com.ichi2.anki.multimedia.MultimediaUtils.canTakePicture
import com.ichi2.compose.ui.dialogs.ActionSheet
import com.ichi2.compose.ui.dialogs.SheetAction
import com.ichi2.compose.ui.dialogs.createSheetDialog
import com.ichi2.anki.common.android.R as CommonR

class MultimediaBottomSheet : DialogFragment() {
    private val viewModel: MultimediaViewModel by activityViewModels()

    val fieldIndex get() = requireArguments().getInt(ARG_FIELD_INDEX)

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val field = requireArguments().getString(ARG_FIELD_NAME).orEmpty()
        val hasCamera = requireContext().canTakePicture()
        return createSheetDialog(requireContext()) {
            val select: (MultimediaAction) -> Unit = { action ->
                viewModel.setMultimediaAction(action)
                dismiss()
            }
            val visualGroup =
                buildList {
                    if (hasCamera) {
                        add(
                            SheetAction(
                                label = stringResource(R.string.note_editor_attach_camera),
                                icon = R.drawable.symbol_photo_camera,
                                detail = stringResource(R.string.note_editor_attach_camera_hint),
                                onClick = { select(OPEN_CAMERA) },
                            ),
                        )
                    }
                    add(
                        SheetAction(
                            label = stringResource(R.string.note_editor_attach_image),
                            icon = R.drawable.symbol_image,
                            detail = stringResource(R.string.note_editor_attach_image_hint),
                            onClick = { select(SELECT_IMAGE_FILE) },
                        ),
                    )
                    add(
                        SheetAction(
                            label = stringResource(CommonString.drawing),
                            icon = R.drawable.symbol_draw,
                            detail = stringResource(R.string.note_editor_attach_drawing_hint),
                            onClick = { select(OPEN_DRAWING) },
                        ),
                    )
                }
            val audioVideoGroup =
                listOf(
                    SheetAction(
                        label = stringResource(CommonString.multimedia_editor_popup_audio),
                        icon = CommonR.drawable.symbol_mic,
                        onClick = { select(SELECT_AUDIO_RECORDING) },
                    ),
                    SheetAction(
                        label = stringResource(R.string.note_editor_attach_audio_file),
                        icon = R.drawable.symbol_audio_file,
                        onClick = { select(SELECT_AUDIO_FILE) },
                    ),
                    SheetAction(
                        label = stringResource(R.string.note_editor_attach_video_file),
                        icon = R.drawable.symbol_video_library,
                        onClick = { select(SELECT_VIDEO_FILE) },
                    ),
                )
            ActionSheet(
                title = stringResource(R.string.note_editor_attach_to_field, field),
                groups = listOf(visualGroup, audioVideoGroup),
                closesOnChoice = false,
                onDismissRequest = ::dismiss,
            )
        }
    }

    enum class MultimediaAction {
        SELECT_IMAGE_FILE,
        SELECT_AUDIO_FILE,
        OPEN_DRAWING,
        SELECT_AUDIO_RECORDING,
        SELECT_VIDEO_FILE,
        OPEN_CAMERA,
    }

    companion object {
        const val TAG = "MultimediaBottomSheet"
        private const val ARG_FIELD_INDEX = "fieldIndex"
        private const val ARG_FIELD_NAME = "fieldName"

        fun forField(
            index: Int,
            name: String,
        ) = MultimediaBottomSheet().apply {
            arguments =
                Bundle().apply {
                    putInt(ARG_FIELD_INDEX, index)
                    putString(ARG_FIELD_NAME, name)
                }
        }
    }
}
