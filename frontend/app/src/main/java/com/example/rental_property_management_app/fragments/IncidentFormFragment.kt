package com.example.rental_property_management_app.fragments

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.rental_property_management_app.R
import com.example.rental_property_management_app.databinding.FragmentIncidentFormBinding
import com.example.rental_property_management_app.models.*
import com.example.rental_property_management_app.models.ImagePurpose.INCIDENT
import com.example.rental_property_management_app.utils.PhotoForm
import com.example.rental_property_management_app.utils.Resource
import com.example.rental_property_management_app.utils.populateRoomCareChoices
import com.example.rental_property_management_app.utils.selectedRoomCareChoice
import com.example.rental_property_management_app.viewmodels.IncidentViewModel
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class IncidentFormFragment : Fragment(R.layout.fragment_incident_form) {
    private val photos = PhotoForm(this, INCIDENT)
    private var _binding: FragmentIncidentFormBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: IncidentViewModel by viewModels()
    private val incidentId get() = arguments?.getLong("incidentId") ?: 0L

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentIncidentFormBinding.bind(view)
        val supplement = incidentId != 0L
        binding.toolbar.setTitle(if (supplement) R.string.rc_supplement_incident else R.string.rc_report_incident)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.initialFields.isVisible = !supplement
        photos.bind(binding.incidentPhoto, INCIDENT, "Ảnh sự cố")
        if (supplement) photos.existing(INCIDENT, arguments?.getString("imageUrl"))
        binding.type.populateRoomCareChoices(resources.getStringArray(R.array.rc_incident_types),
            savedInstanceState?.getInt(TYPE) ?: 0)
        binding.priority.populateRoomCareChoices(resources.getStringArray(R.array.rc_incident_priorities),
            savedInstanceState?.getInt(PRIORITY) ?: IncidentPriority.MEDIUM.ordinal)
        binding.submit.setOnClickListener { submit(supplement) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.save.collect { result ->
                binding.progress.isVisible = result is Resource.Loading
                binding.submit.isEnabled = result !is Resource.Loading
                binding.error.isVisible = result is Resource.Error
                binding.error.text = result?.message
                if (result is Resource.Success) {
                    Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        R.string.rc_incident_saved, Snackbar.LENGTH_SHORT).show()
                    findNavController().navigateUp()
                }
            }
        }
    }

    private fun submit(supplement: Boolean) {
        val title = binding.title.text.toString().trim()
        val description = binding.description.text.toString().trim()
        if (supplement) {
            if (description.isBlank() && !photos.changed(INCIDENT)) {
                binding.description.error = getString(R.string.rc_incident_requires_supplement)
                return
            }
            photos.submit(binding.submit) { urls ->
                viewModel.supplement(incidentId, UpdateIncidentRequest(description.ifBlank { null }, urls[INCIDENT]))
            }
        } else {
            if (title.isBlank() || description.isBlank()) {
                if (title.isBlank()) binding.title.error = getString(R.string.rc_required)
                if (description.isBlank()) binding.description.error = getString(R.string.rc_required)
                return
            }
            val type = IncidentType.entries[binding.type.selectedRoomCareChoice()]
            val priority = IncidentPriority.entries[binding.priority.selectedRoomCareChoice()]
            photos.submit(binding.submit) { urls ->
                viewModel.create(CreateIncidentRequest(type, title, description, priority, urls[INCIDENT]))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        _binding?.let {
            outState.putInt(TYPE, it.type.selectedRoomCareChoice())
            outState.putInt(PRIORITY, it.priority.selectedRoomCareChoice())
        }
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val TYPE = "incident_type"
        const val PRIORITY = "incident_priority"
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
