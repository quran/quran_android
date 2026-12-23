package com.quran.labs.androidquran.ui.fragment

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import com.google.android.material.textfield.TextInputEditText
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.CollectionNameException
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.presenter.bookmark.AddTagDialogPresenter
import com.quran.mobile.feature.sync.SignInReminder
import dev.zacsweers.metro.Inject
import com.quran.mobile.feature.ayahbookmark.R as AyahBookmarkR

class AddTagDialog : DialogFragment() {

  @Inject
  internal lateinit var addTagDialogPresenter: AddTagDialogPresenter

  @Inject
  internal lateinit var signInReminder: SignInReminder

  private var textInputEditText: TextInputEditText? = null

  override fun onAttach(context: Context) {
    super.onAttach(context)
    (context.applicationContext as QuranApplication).applicationComponent.inject(this)
  }

  override fun onStart() {
    super.onStart()
    addTagDialogPresenter.bind(this)
  }

  override fun onStop() {
    addTagDialogPresenter.unbind(this)
    super.onStop()
  }

  override fun onResume() {
    super.onResume()
    (dialog as AlertDialog).let {
      it.getButton(Dialog.BUTTON_POSITIVE)
          .setOnClickListener {
            val id = arguments?.getString(EXTRA_ID)
            val name = textInputEditText?.text.toString()
            val success = addTagDialogPresenter.validate(name, id)
            if (success) {
              if (id != null) {
                addTagDialogPresenter.updateTag(Tag(id, name), ::dismissAfterPersistence)
              } else {
                addTagDialogPresenter.addTag(name, ::onTagAdded)
              }
            }
          }
    }

    textInputEditText?.requestFocus()
  }

  override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
    val args = arguments
    val id = args?.getString(EXTRA_ID)
    val originalName = args?.getString(EXTRA_NAME, "") ?: ""

    val activity = requireActivity()
    val inflater = activity.layoutInflater

    @SuppressLint("InflateParams")
    val layout = inflater.inflate(R.layout.tag_dialog, null)

    val builder = AlertDialog.Builder(activity, R.style.QuranDialogTheme)
    builder.setTitle(if (id == null) AyahBookmarkR.string.ayahbookmark_new_collection else R.string.edit_tag)

    val text = layout.findViewById<TextInputEditText>(R.id.tag_name)
    if (id != null) {
      text.setText(originalName)
      text.setSelection(originalName.length)
    }

    textInputEditText = text

    builder.setView(layout)
    builder.setPositiveButton(getString(R.string.dialog_ok)) { _, _ -> }

    return builder.create()
  }

  fun onBlankTagName() {
    textInputEditText?.error = activity?.getString(AyahBookmarkR.string.ayahbookmark_collection_name_empty)
  }

  fun onDuplicateTagName(name: String) {
    textInputEditText?.error =
      activity?.getString(AyahBookmarkR.string.ayahbookmark_collection_name_duplicate, name)
  }

  fun onInvalidTagName(exception: CollectionNameException) {
    when (exception) {
      is CollectionNameException.Duplicate -> onDuplicateTagName(exception.existingName)
      is CollectionNameException.Reserved -> textInputEditText?.error =
        activity?.getString(AyahBookmarkR.string.ayahbookmark_collection_name_reserved, exception.name.trim())
      is CollectionNameException.TooShort -> onBlankTagName()
      is CollectionNameException.TooLong -> textInputEditText?.error =
        activity?.getString(AyahBookmarkR.string.ayahbookmark_collection_name_too_long)
    }
  }

  fun onSaveError() {
    textInputEditText?.error = activity?.getString(R.string.tag_save_error)
  }

  private fun onTagAdded() {
    val activity = requireActivity()
    val tagBookmarkDialog =
      parentFragmentManager.findFragmentByTag(TagBookmarkDialog.TAG) as? TagBookmarkDialog
    dismissAfterPersistence()
    if (tagBookmarkDialog != null) {
      tagBookmarkDialog.hasCreatedTag = true
    } else {
      signInReminder.showAfterCreatingCollection(activity)
    }
  }

  private fun dismissAfterPersistence() {
    if (isResumed && !parentFragmentManager.isStateSaved) {
      dismiss()
    }
  }

  override fun onActivityCreated(savedInstanceState: Bundle?) {
    super.onActivityCreated(savedInstanceState)
    dialog?.window?.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
  }

  companion object {
    const val TAG = "AddTagDialog"

    private const val EXTRA_ID = "id"
    private const val EXTRA_NAME = "name"

    fun newInstance(id: String, name: String): AddTagDialog {
      val args = Bundle()
      args.putString(EXTRA_ID, id)
      args.putString(EXTRA_NAME, name)
      val dialog = AddTagDialog()
      dialog.arguments = args
      return dialog
    }
  }

}
