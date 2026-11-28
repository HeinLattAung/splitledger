-- V6: the icon a group shows in the app (trip, home, food, ...). NULL lets the app pick one
-- from the group's name, which is what existing groups get.
ALTER TABLE expense_groups
    ADD COLUMN icon VARCHAR(16);
