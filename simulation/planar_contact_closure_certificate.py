"""Exact contact-column certificate for planar whole-group closure."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from fractions import Fraction

from simulation.planar_contact_rank_reference import (
    PlanarContact, _exact_arm, audit_planar_contact_impulse_rank,
)


def audit_planar_contact_group_closure_certificate(
    body_ids: Sequence[str], contacts: Sequence[PlanarContact],
    body_center_positions_m: Mapping[str, tuple[float, float]],
) -> dict:
    """Sum body contact columns about one origin without fitting impulses."""
    if (not isinstance(body_center_positions_m, Mapping)
            or set(body_center_positions_m) != set(body_ids)):
        raise ValueError("origin closure requires one center for every named body")
    graph = audit_planar_contact_impulse_rank(
        body_ids, contacts, body_ids, body_ids, body_center_positions_m)
    centers = {body: _exact_arm(body_center_positions_m[body], "body center position")
               for body in graph["body_order"]}
    row_by_equation = {name: [Fraction(value) for value in row]
                       for name, row in zip(graph["equation_order"],
                                            graph["sensitivity_rows_exact"])}
    width = len(graph["variable_order"])
    total_x = [Fraction(0)] * width
    total_y = [Fraction(0)] * width
    origin_angular = [Fraction(0)] * width
    for body in graph["body_order"]:
        x_row = row_by_equation[f"{body}:net_linear_impulse_x_Ns"]
        y_row = row_by_equation[f"{body}:net_linear_impulse_y_Ns"]
        angular_row = row_by_equation[f"{body}:net_angular_impulse_z_Nms"]
        cx, cy = centers[body]
        total_x = [total_x[index] + x_row[index] for index in range(width)]
        total_y = [total_y[index] + y_row[index] for index in range(width)]
        origin_angular = [origin_angular[index] + angular_row[index]
                          + cx * y_row[index] - cy * x_row[index]
                          for index in range(width)]
    environment_contacts = sorted(contact.contact_id for contact in contacts
                                  if contact.right_body is None)
    if graph["shared_contact_geometry_status"] == "MODEL_CONFLICT_SHARED_CONTACT_POINT":
        status = "MODEL_CONFLICT_SHARED_CONTACT_POINT"
    elif environment_contacts:
        status = "EXPLICIT_ENVIRONMENT_REACTION_COLUMNS"
    elif any(total_x) or any(total_y) or any(origin_angular):
        status = "MODEL_CONFLICT_NONCANCELLING_INTERNAL_CONTACT"
    else:
        status = "INTERNAL_CONTACTS_CANCEL_ABOUT_ORIGIN"
    return {
        "method": "EXACT_PLANAR_CONTACT_TO_GROUP_CLOSURE_CERTIFICATE",
        "body_order": graph["body_order"],
        "contact_order": graph["contact_order"],
        "variable_order": graph["variable_order"],
        "status": status,
        "environment_contact_ids": environment_contacts,
        "total_linear_x_contact_coefficients_exact": [str(value) for value in total_x],
        "total_linear_y_contact_coefficients_exact": [str(value) for value in total_y],
        "origin_angular_contact_coefficients_exact": [str(value)
                                                      for value in origin_angular],
        "two_body_contact_geometry_checks": graph["two_body_contact_geometry_checks"],
        "contact_impulse_values_Ns": None,
        "assumptions": ["EXACT_COMMON_PLANAR_WORLD_ORIGIN_AND_EVENT_TIME_CENTERS",
                        "FIXED_CONTACT_AND_PARTICIPANT_GRAPH",
                        "BODY_BODY_ACTION_REACTION_AT_SHARED_WORLD_POINT"],
        "physical_validation_status": "UNVERIFIED",
    }
